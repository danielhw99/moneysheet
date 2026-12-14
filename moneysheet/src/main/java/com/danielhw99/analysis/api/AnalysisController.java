package com.danielhw99.analysis.api;

import java.time.YearMonth;
import com.danielhw99.analysis.service.AnalysisService;
import com.danielhw99.auth.security.AuthPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RequestParam;
import com.danielhw99.transaction.api.TransactionDirectionValue;

@RestController
public class AnalysisController {
    private final AnalysisService service;
    public AnalysisController(AnalysisService service) { this.service=service; }
    @GetMapping({"/api/v1/analysis/months", "/api/v2/analysis/months"})
    @Operation(summary="본인 생성 월 목록",description="저장된 본인 월만 최신순으로 반환합니다. 조회로 예산을 생성하지 않습니다.")
    public ResponseEntity<AnalysisDtos.Months> months(@AuthenticationPrincipal AuthPrincipal user) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.months(user.userId()));
    }
    @GetMapping({"/api/v1/months/{month}/analysis", "/api/v2/months/{month}/analysis"})
    @Operation(summary="월 현황 및 결제수단 사용액",description="예산 기준 Monthly 요약과 실제 내역 지출+고정비 지급 합계를 구분합니다.")
    public ResponseEntity<AnalysisDtos.Overview> overview(@AuthenticationPrincipal AuthPrincipal user,
            @Parameter(schema=@Schema(type="string",pattern="^[0-9]{4}-(0[1-9]|1[0-2])$")) @PathVariable YearMonth month) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.overview(user.userId(),month));
    }

    @GetMapping({"/api/v1/months/{month}/analysis/transactions", "/api/v2/months/{month}/analysis/transactions"})
    @Operation(summary="내역 카테고리·결제수단별 분석",description="월 전체의 지출 또는 입금을 ID별 집계합니다. 미분류·미지정은 null ID입니다.")
    public ResponseEntity<AnalysisDtos.Transactions> transactions(@AuthenticationPrincipal AuthPrincipal user,
            @PathVariable YearMonth month,@RequestParam TransactionDirectionValue direction,@RequestParam TransactionAnalysisGroup groupBy) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.transactions(user.userId(),month,direction,groupBy));
    }
    @GetMapping({"/api/v1/months/{month}/analysis/fixed-payments", "/api/v2/months/{month}/analysis/fixed-payments"})
    @Operation(summary="고정비 항목·결제수단별 분석",description="항목별은 미지급 항목도 포함합니다. 결제수단별 행의 budget·remaining은 null이며 실제 지급액만 집계합니다.")
    public ResponseEntity<AnalysisDtos.FixedPayments> fixedPayments(@AuthenticationPrincipal AuthPrincipal user,
            @PathVariable YearMonth month,@RequestParam FixedAnalysisGroup groupBy) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.fixedPayments(user.userId(),month,groupBy));
    }
}
