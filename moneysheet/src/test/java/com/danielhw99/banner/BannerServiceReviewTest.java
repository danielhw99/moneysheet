package com.danielhw99.banner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.danielhw99.banner.api.BannerDtos;
import com.danielhw99.banner.api.BannerDtos.Input;
import com.danielhw99.banner.api.BannerDtos.Target;
import com.danielhw99.banner.config.BannerProperties;
import com.danielhw99.banner.repository.BannerRepository;
import com.danielhw99.banner.repository.BannerRepository.Row;
import com.danielhw99.banner.service.BannerImageStore;
import com.danielhw99.banner.service.BannerPolicy;
import com.danielhw99.banner.service.BannerService;
import com.danielhw99.common.error.ApiException;
import com.danielhw99.idempotency.IdempotentWrites;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class BannerServiceReviewTest {
    private final Instant now=Instant.parse("2026-12-09T00:00:00Z");
    private final BannerRepository repository=mock(BannerRepository.class);
    private final BannerImageStore store=mock(BannerImageStore.class);
    private final IdempotentWrites writes=mock(IdempotentWrites.class);
    private final BannerProperties properties=new BannerProperties();
    private final BannerService service=new BannerService(repository,new BannerPolicy(properties),null,store,properties,writes,JsonMapper.builder().findAndAddModules().build(),Clock.fixed(now,ZoneOffset.UTC));
    private Input input(Instant start,Instant end) {return new Input("배너","","배너","announcement",List.of("home"),0,
            start==null?null:start.atOffset(ZoneOffset.UTC),end==null?null:end.atOffset(ZoneOffset.UTC),new Target("install",null,null,null));}
    private Row row(long id,Input input,boolean enabled,boolean image,Instant archived) {
        return new Row(id,1L,input,enabled,null,archived,image?new BannerRepository.Image(1L,"key","image/png",10,10,10,"hash"):null,now,now);
    }
    private Row stub(boolean image) {
        var row=row(1L,input(null,null),false,image,null);when(repository.find(1L,false)).thenReturn(Optional.of(row));return row;
    }
    @Test void imageLessDraftCanBeEditedAndKeepsNullImage() {
        var row=stub(false);var i=row.input();
        var update=new BannerDtos.Update(1L,false,i.title(),i.description(),i.imageAlt(),i.kind(),i.placements(),i.displayOrder(),null,null,i.target());
        assertThat(service.save(7L,1L,update,null).image()).isNull();
        verify(repository).update(eq(row),any(),eq(false),isNull(),any());
    }
    @Test void archivedCreationReplayReturnsExistingId() {
        var archived=row(1L,input(null,null),false,false,now);
        when(repository.find(1L,true)).thenReturn(Optional.of(archived));
        when(writes.execute(anyLong(),any(),eq("banners"),any(),any(),any(),any(),any()))
                .thenAnswer(call->{Function<Long,BannerDtos.Detail> replay=call.getArgument(6);return replay.apply(1L);});
        assertThat(service.create(7L,"original-key",input(null,null),null).id().value()).isEqualTo(1L);
        assertThatThrownBy(()->service.read(1L)).isInstanceOf(ApiException.class);
    }
    @Test void expiredBannerDoesNotReadFilesButFutureScheduleIsChecked() {
        properties.setEnabled(true);
        var expired=row(2L,input(null,now),true,true,null);
        when(repository.enabled()).thenReturn(List.of(expired));
        assertThat(service.published("home").items()).isEmpty();verifyNoInteractions(store);
        var scheduled=row(3L,input(now.plusSeconds(60),null),true,true,null);
        when(repository.enabled()).thenReturn(List.of(scheduled));when(store.available("key","hash")).thenReturn(true);
        assertThat(service.published("home").nextChangeAt()).isEqualTo(now.plusSeconds(60));
        verify(store).available("key","hash");
    }
    @Test void historicalOverlapDoesNotBlockPublishingNow() {
        stub(true);when(store.available("key","hash")).thenReturn(true);
        when(repository.enabled()).thenReturn(java.util.stream.LongStream.range(2,13)
                .mapToObj(id->row(id,input(now.minusSeconds(100),now.minusSeconds(1)),true,true,null)).toList());
        assertThatCode(()->service.visibility(7L,1L,new BannerDtos.Visibility(1L,true))).doesNotThrowAnyException();
    }
    @Test void overlapFromNowStillBlocksEleventhBanner() {
        stub(true);when(store.available("key","hash")).thenReturn(true);
        when(repository.enabled()).thenReturn(java.util.stream.LongStream.range(2,12)
                .mapToObj(id->row(id,input(null,null),true,true,null)).toList());
        assertThatThrownBy(()->service.visibility(7L,1L,new BannerDtos.Visibility(1L,true))).isInstanceOf(ApiException.class);
    }
    @Test void stoppingIgnoresRemovedHostButRepublishingDoesNot() {
        var i=new Input("광고","","광고","advertisement",List.of("home"),0,null,null,new Target("external",null,null,"https://removed.example/offer"));
        var row=row(1L,i,true,true,null);when(repository.find(1L,false)).thenReturn(Optional.of(row));
        assertThatCode(()->service.visibility(7L,1L,new BannerDtos.Visibility(1L,false))).doesNotThrowAnyException();
        verify(repository).update(eq(row),eq(i),eq(false),eq(1L),any());
        assertThatThrownBy(()->service.visibility(7L,1L,new BannerDtos.Visibility(1L,true))).isInstanceOf(ApiException.class);
    }
    @Test void versionedWritesLockActorBeforeGlobalBannerLock() {
        var row=stub(false);when(repository.find(1L,true)).thenReturn(Optional.of(row));service.archive(7L,1L,1L);
        assertThat(mockingDetails(repository).getInvocations().stream().map(call->call.getMethod().getName()).filter(name->name.startsWith("lock")).toList())
                .containsExactly("lockActor","lock");
    }
}
