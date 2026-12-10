package com.danielhw99.banner.repository;

import com.danielhw99.banner.api.BannerDtos.Input;
import com.danielhw99.banner.api.BannerDtos.Target;
import com.danielhw99.banner.service.BannerImageNormalizer.Normalized;
import com.danielhw99.common.error.ApiException;
import com.danielhw99.common.error.ErrorCode;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;

@Repository
public class BannerRepository {
    public record Image(long id,String key,String mime,int length,int width,int height,String checksum) {}
    public record Row(long id,long version,Input input,boolean enabled,Instant firstEnabledAt,Instant archivedAt,
            Image image,Instant createdAt,Instant updatedAt) {}
    public record ChangeRow(long id,String action,Long version,String snapshot,Instant createdAt) {}
    private static final String SELECT="SELECT b.*,i.id image_id,i.storage_key,i.mime,i.byte_length,i.width,i.height,i.checksum "
            +"FROM banners b LEFT JOIN banner_images i ON i.id=b.current_image_id ";
    private final JdbcTemplate jdbc;
    public BannerRepository(JdbcTemplate jdbc) {this.jdbc=jdbc;}
    public void lockActor(long actor) {
        if(jdbc.queryForList("SELECT id FROM users WHERE id=? FOR UPDATE",Long.class,actor).isEmpty())
            throw new ApiException(ErrorCode.UNAUTHENTICATED);
    }
    public void lock() {jdbc.queryForObject("SELECT id FROM banner_write_lock WHERE id=1 FOR UPDATE",Integer.class);}
    public Optional<Row> find(long id,boolean archived) {
        return jdbc.query(SELECT+"WHERE b.id=?"+(archived?"":" AND b.archived_at IS NULL"),this::row,id).stream().findFirst();
    }
    public List<Row> page(Long cursor,int limit,boolean archived) {
        return jdbc.query(SELECT+"WHERE (? IS NULL OR b.id<?)"+(archived?"":" AND b.archived_at IS NULL")
                +" ORDER BY b.id DESC LIMIT ?",this::row,cursor,cursor,limit);
    }
    public List<Row> enabled() {
        return jdbc.query(SELECT+"WHERE b.enabled=b'1' AND b.archived_at IS NULL ORDER BY b.display_order,b.id",this::row);
    }
    public long create(Input input,Instant now) {
        long id=insert("INSERT INTO banners(title,description,image_alt,kind,target_type,target_value,display_order,starts_at,ends_at,created_at,updated_at,background_color) VALUES(?,?,?,?,?,?,?,?,?,?,?,?)",
                input.title(),input.description(),input.imageAlt(),input.kind(),input.target().type(),targetValue(input.target()),
                input.displayOrder(),time(input.startsAt()==null?null:input.startsAt().toInstant()),time(input.endsAt()==null?null:input.endsAt().toInstant()),time(now),time(now),input.backgroundColor());
        placements(id,input.placements()); return id;
    }
    public long addImage(long id,String key,Normalized image,Instant now) {
        return insert("INSERT INTO banner_images(banner_id,storage_key,mime,byte_length,width,height,checksum,created_at) VALUES(?,?,?,?,?,?,?,?)",
                id,key,image.mime(),image.bytes().length,image.width(),image.height(),image.checksum(),time(now));
    }
    public void attachDraftImage(long id,long image) {jdbc.update("UPDATE banners SET current_image_id=? WHERE id=?",image,id);}
    public void update(Row previous,Input input,boolean enabled,Long image,Instant now) {
        int changed=jdbc.update("UPDATE banners SET version=version+1,title=?,description=?,image_alt=?,kind=?,target_type=?,target_value=?,display_order=?,"
                +"enabled=?,starts_at=?,ends_at=?,current_image_id=?,first_enabled_at=CASE WHEN ? AND first_enabled_at IS NULL THEN ? ELSE first_enabled_at END,updated_at=?,background_color=? "
                +"WHERE id=? AND version=? AND archived_at IS NULL",
                input.title(),input.description(),input.imageAlt(),input.kind(),input.target().type(),targetValue(input.target()),input.displayOrder(),enabled,
                time(input.startsAt()==null?null:input.startsAt().toInstant()),time(input.endsAt()==null?null:input.endsAt().toInstant()),image,enabled,time(now),time(now),input.backgroundColor(),previous.id(),previous.version());
        if(changed!=1) throw new ApiException(ErrorCode.CONFLICT);
        placements(previous.id(),input.placements());
    }
    public void archive(Row row,Instant now) {
        if(jdbc.update("UPDATE banners SET version=version+1,enabled=b'0',archived_at=?,updated_at=? WHERE id=? AND version=? AND archived_at IS NULL",
                time(now),time(now),row.id(),row.version())!=1) throw new ApiException(ErrorCode.CONFLICT);
    }
    public void audit(long id,long actor,String action,long version,String snapshot,Instant now) {
        jdbc.update("INSERT INTO banner_changes(banner_id,actor_user_id,action,version,snapshot,created_at) VALUES(?,?,?,?,?,?)",id,actor,action,version,snapshot,time(now));
    }
    public List<ChangeRow> changes(long id,Long cursor,int limit) {
        return jdbc.query("SELECT id,action,version,snapshot,created_at FROM banner_changes WHERE banner_id=? AND (? IS NULL OR id<?) ORDER BY id DESC LIMIT ?",
                (r,n)->new ChangeRow(r.getLong("id"),r.getString("action"),(Long)r.getObject("version"),r.getString("snapshot"),instant(r,"created_at")),id,cursor,cursor,limit);
    }
    private void placements(long id,List<String> values) {
        jdbc.update("DELETE FROM banner_placements WHERE banner_id=?",id);
        for(String value:values) jdbc.update("INSERT INTO banner_placements(banner_id,placement) VALUES(?,?)",id,value);
    }
    private Row row(ResultSet r,int index) throws SQLException {
        String type=r.getString("target_type"),value=r.getString("target_value");
        var target=new Target(type,type.equals("screen")?value:null,type.equals("releaseNotes")?value:null,type.equals("external")?value:null);
        Instant start=instant(r,"starts_at"),end=instant(r,"ends_at");
        long id=r.getLong("id");
        var input=new Input(r.getString("title"),r.getString("description"),r.getString("image_alt"),r.getString("kind"),
                jdbc.queryForList("SELECT placement FROM banner_placements WHERE banner_id=? ORDER BY placement",String.class,id),r.getInt("display_order"),
                start==null?null:start.atOffset(ZoneOffset.UTC),end==null?null:end.atOffset(ZoneOffset.UTC),target,r.getString("background_color"));
        Long imageId=(Long)r.getObject("image_id");
        Image image=imageId==null?null:new Image(imageId,r.getString("storage_key"),r.getString("mime"),r.getInt("byte_length"),r.getInt("width"),r.getInt("height"),r.getString("checksum"));
        return new Row(id,r.getLong("version"),input,r.getBoolean("enabled"),instant(r,"first_enabled_at"),instant(r,"archived_at"),image,instant(r,"created_at"),instant(r,"updated_at"));
    }
    private long insert(String sql,Object... args) {
        var keys=new GeneratedKeyHolder();
        jdbc.update(connection->{var statement=connection.prepareStatement(sql,Statement.RETURN_GENERATED_KEYS);
            for(int i=0;i<args.length;i++) statement.setObject(i+1,args[i]); return statement;},keys);
        return keys.getKey().longValue();
    }
    private static Instant instant(ResultSet result,String name) throws SQLException {
        LocalDateTime value=result.getObject(name,LocalDateTime.class);return value==null?null:value.toInstant(ZoneOffset.UTC);
    }
    public static LocalDateTime time(Instant value) {return value==null?null:LocalDateTime.ofInstant(value,ZoneOffset.UTC);}
    private String targetValue(Target target) {
        return switch(target.type()) {case "screen"->target.screen();case "releaseNotes"->target.version();case "external"->target.url();default->null;};
    }
}
