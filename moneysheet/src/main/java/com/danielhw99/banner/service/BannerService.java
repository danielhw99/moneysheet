package com.danielhw99.banner.service;

import com.danielhw99.banner.api.BannerDtos;
import com.danielhw99.banner.api.BannerDtos.Detail;
import com.danielhw99.banner.api.BannerDtos.Input;
import com.danielhw99.banner.api.BannerDtos.Update;
import com.danielhw99.banner.config.BannerProperties;
import com.danielhw99.banner.repository.BannerRepository;
import com.danielhw99.banner.repository.BannerRepository.Row;
import com.danielhw99.common.api.ApiId;
import com.danielhw99.common.error.ApiException;
import com.danielhw99.common.error.ErrorCode;
import com.danielhw99.idempotency.IdempotentWrites;
import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.databind.json.JsonMapper;

@Service
public class BannerService {
    private final BannerRepository repository;
    private final BannerPolicy policy;
    private final BannerImageNormalizer normalizer;
    private final BannerImageStore store;
    private final BannerProperties properties;
    private final IdempotentWrites writes;
    private final JsonMapper mapper;
    private final Clock clock;
    public BannerService(BannerRepository repository,BannerPolicy policy,BannerImageNormalizer normalizer,
            BannerImageStore store,BannerProperties properties,IdempotentWrites writes,JsonMapper mapper,Clock clock) {
        this.repository=repository;this.policy=policy;this.normalizer=normalizer;this.store=store;
        this.properties=properties;this.writes=writes;this.mapper=mapper;this.clock=clock;
    }
    @Transactional
    public Detail create(long actor,String key,Input data,MultipartFile file) {
        Input input=policy.validate(data);
        var image=file==null?null:normalizer.normalize(file);
        // Existing receipt storage is month-partitioned. This fixed technical scope is not a financial month.
        return writes.execute(actor,key,"banners",YearMonth.of(2000,1),Map.of("data",creationData(input),"fileSha256",image==null?"":image.sourceChecksum()),()->{
            repository.lock(); Instant now=clock.instant();
            long id=repository.create(input,now);
            if(image!=null) repository.attachDraftImage(id,saveImage(id,image,now));
            Detail result=detail(required(id,false)); audit(actor,"created",result,now);return result;
        },id->detail(required(id,true)),result->result.id().value());
    }
    @Transactional
    public Detail save(long actor,long id,Update update,MultipartFile file) {
        Input input=policy.validate(update.input());
        var image=file==null?null:normalizer.normalize(file);
        repository.lockActor(actor);repository.lock(); Row row=required(id,false); version(row,update.version());
        Instant now=clock.instant();
        Long imageId=null;
        if(image!=null) imageId=saveImage(id,image,now);
        else if(row.image()!=null) imageId=row.image().id();
        if(update.enabled()) publishing(id,input,imageId,image==null?row.image():null,image!=null);
        repository.update(row,input,update.enabled(),imageId,now);
        Detail result=detail(required(id,false));audit(actor,image==null?"updated":"updated.image",result,now);return result;
    }
    @Transactional
    public Detail visibility(long actor,long id,BannerDtos.Visibility update) {
        repository.lockActor(actor);repository.lock();Row row=required(id,false);version(row,update.version());
        Input input=update.enabled()?policy.validate(row.input()):row.input();Instant now=clock.instant();
        Long imageId=row.image()==null?null:row.image().id();
        if(update.enabled()) publishing(id,input,imageId,row.image(),false);
        repository.update(row,input,update.enabled(),imageId,now);
        Detail result=detail(required(id,false));audit(actor,update.enabled()?"enabled":"disabled",result,now);return result;
    }
    @Transactional
    public void archive(long actor,long id,long expected) {
        repository.lockActor(actor);repository.lock();Row row=required(id,false);version(row,expected);Instant now=clock.instant();
        repository.archive(row,now);audit(actor,"archived",detail(required(id,true)),now);
    }
    @Transactional(readOnly=true)
    public Detail read(long id) {return detail(required(id,false));}
    @Transactional(readOnly=true)
    public BannerDtos.Page<Detail> page(Long cursor,int limit,boolean archived) {
        paging(cursor,limit);var rows=repository.page(cursor,limit+1,archived);
        return new BannerDtos.Page<>(rows.stream().limit(limit).map(this::detail).toList(),rows.size()>limit?Long.toString(rows.get(limit-1).id()):null);
    }
    @Transactional(readOnly=true)
    public BannerDtos.Page<BannerDtos.Change> changes(long id,Long cursor,int limit) {
        paging(cursor,limit);required(id,true);var rows=repository.changes(id,cursor,limit+1);
        return new BannerDtos.Page<>(rows.stream().limit(limit).map(r->new BannerDtos.Change(new ApiId(r.id()),r.action(),r.version(),r.snapshot(),r.createdAt())).toList(),
                rows.size()>limit?Long.toString(rows.get(limit-1).id()):null);
    }
    @Transactional(readOnly=true)
    public BannerDtos.PublicList published(String placement) {
        if(!List.of("home","daily").contains(placement)) throw BannerPolicy.invalid("placement");
        if(!properties.isEnabled()) return new BannerDtos.PublicList(List.of(),null);
        Instant now=clock.instant(),next=null;var items=new ArrayList<BannerDtos.PublicBanner>();
        for(Row row:repository.enabled()) {
            if(!row.input().placements().contains(placement) || row.image()==null) continue;
            Instant start=start(row.input()),end=end(row.input());
            if(end!=null && !end.isAfter(now)) continue;
            if(!store.available(row.image().key(),row.image().checksum())) continue;
            for(Instant boundary:new Instant[]{start,end}) if(boundary!=null && boundary.isAfter(now) && (next==null || boundary.isBefore(next))) next=boundary;
            if(BannerPolicy.live(row.enabled(),start,end,now)) items.add(new BannerDtos.PublicBanner(new ApiId(row.id()),row.input().title(),row.input().description(),
                    row.input().imageAlt(),row.input().kind(),"/api/v1/banners/"+row.id()+"/image",row.image().checksum(),row.input().target(),row.input().backgroundColor()));
        }
        return new BannerDtos.PublicList(items,next);
    }
    public record ImageContent(byte[] bytes,String mime,String checksum) {}
    @Transactional(readOnly=true)
    public ImageContent image(long id,boolean admin) {
        if(!properties.isEnabled()) throw new ApiException(ErrorCode.NOT_FOUND);
        Row row=required(id,false);
        if(!admin && !BannerPolicy.live(row.enabled(),start(row.input()),end(row.input()),clock.instant())) throw new ApiException(ErrorCode.NOT_FOUND);
        if(row.image()==null) throw new ApiException(ErrorCode.NOT_FOUND);
        return new ImageContent(store.read(row.image().key(),row.image().checksum()),row.image().mime(),row.image().checksum());
    }
    private long saveImage(long id,BannerImageNormalizer.Normalized image,Instant now) {
        if(!TransactionSynchronizationManager.isSynchronizationActive()) throw new IllegalStateException("Banner write requires a transaction");
        String key=store.write(image);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCompletion(int status) {
                if(status==STATUS_ROLLED_BACK) store.delete(key);
            }
        });
        return repository.addImage(id,key,image,now);
    }
    private void publishing(long id,Input input,Long imageId,BannerRepository.Image image,boolean newImage) {
        if(imageId==null || (!newImage && (image==null || !store.available(image.key(),image.checksum())))) throw BannerPolicy.invalid("file");
        Instant now=clock.instant();
        if(end(input)!=null && !end(input).isAfter(now)) throw BannerPolicy.invalid("endsAt");
        var others=repository.enabled();
        for(String placement:input.placements()) {
            var events=new TreeMap<Instant,Integer>();
            interval(events,input,now);
            for(Row row:others) if(row.id()!=id && row.input().placements().contains(placement)) interval(events,row.input(),now);
            int count=0;
            for(var event:events.entrySet()) {count+=event.getValue();if(count>10) throw new ApiException(ErrorCode.CONFLICT,"placements","같은 위치에 동시에 게시할 수 있는 배너는 10개까지예요.");}
        }
    }
    private void interval(TreeMap<Instant,Integer> events,Input input,Instant now) {
        Instant start=start(input),end=end(input);
        if(end!=null && !end.isAfter(now)) return;
        events.merge(start==null || start.isBefore(now)?now:start,1,Integer::sum);
        events.merge(end==null?Instant.MAX:end,-1,Integer::sum);
    }
    private Detail detail(Row row) {
        Input i=row.input();Instant now=clock.instant();String status;
        if(row.archivedAt()!=null) status="archived";
        else if(!row.enabled()) status=row.firstEnabledAt()==null?"draft":"disabled";
        else if(end(i)!=null && !now.isBefore(end(i))) status="expired";
        else if(start(i)!=null && now.isBefore(start(i))) status="scheduled";
        else status="live";
        var image=row.image();
        return new Detail(new ApiId(row.id()),row.version(),i.title(),i.description(),i.imageAlt(),i.kind(),i.placements(),i.displayOrder(),row.enabled(),start(i),end(i),i.target(),
                image==null?null:new BannerDtos.Image(new ApiId(image.id()),"/api/v1/admin/banners/"+row.id()+"/image",image.mime(),image.length(),image.width(),image.height(),image.checksum()),status,row.createdAt(),row.updatedAt(),i.backgroundColor());
    }
    Object creationData(Input input) {
        var data=(tools.jackson.databind.node.ObjectNode) mapper.valueToTree(input);
        if(BannerDtos.DEFAULT_BACKGROUND_COLOR.equals(input.backgroundColor())) data.remove("backgroundColor");
        return data;
    }
    private void audit(long actor,String action,Detail result,Instant now) {repository.audit(result.id().value(),actor,action,result.version(),mapper.writeValueAsString(result),now);}
    private Row required(long id,boolean archived) {return repository.find(id,archived).orElseThrow(()->new ApiException(ErrorCode.NOT_FOUND));}
    private void version(Row row,Long expected) {if(expected==null || row.version()!=expected) throw new ApiException(ErrorCode.CONFLICT,"version","최신 배너를 확인한 뒤 다시 저장해 주세요.");}
    private void paging(Long cursor,int limit) {if((cursor!=null && cursor<1) || limit<1 || limit>100) throw BannerPolicy.invalid("cursor");}
    private static Instant start(Input input) {return input.startsAt()==null?null:input.startsAt().toInstant();}
    private static Instant end(Input input) {return input.endsAt()==null?null:input.endsAt().toInstant();}
}
