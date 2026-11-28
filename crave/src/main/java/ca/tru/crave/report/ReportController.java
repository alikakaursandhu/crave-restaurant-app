package ca.tru.crave.report;

import ca.tru.crave.audit.AuditEntry;
import ca.tru.crave.audit.AuditRepository;
import ca.tru.crave.common.PageDto;
import ca.tru.crave.report.ReportService.Analytics;
import ca.tru.crave.report.ReportService.Dashboard;
import ca.tru.crave.report.ReportService.SalesReport;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import org.springframework.data.domain.PageRequest;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ReportController {

    private final ReportService reports;
    private final AuditRepository audit;
    private final Clock clock;

    public ReportController(ReportService reports, AuditRepository audit, Clock clock) {
        this.reports = reports;
        this.audit = audit;
        this.clock = clock;
    }

    @GetMapping("/api/manager/dashboard")
    public Dashboard dashboard(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                               @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        LocalDate today = LocalDate.now(clock);
        return reports.dashboard(from == null ? today : from, to == null ? today : to);
    }

    @GetMapping("/api/manager/reports/sales")
    public SalesReport sales(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                             @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return reports.sales(from, to);
    }

    @GetMapping("/api/manager/reports/sales.csv")
    public ResponseEntity<byte[]> salesCsv(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                           @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        String csv = reports.salesCsv(reports.sales(from, to));
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"crave-sales-" + from + "-to-" + to + ".csv\"")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(csv.getBytes(StandardCharsets.UTF_8));
    }

    @GetMapping("/api/manager/analytics")
    public Analytics analytics(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                               @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return reports.analytics(from, to);
    }

    @GetMapping("/api/manager/audit")
    public PageDto<AuditEntry> auditLog(@RequestParam(defaultValue = "0") int page) {
        return PageDto.of(audit.findAllByOrderByCreatedAtDesc(PageRequest.of(Math.max(0, page), 25)), e -> e);
    }
}
