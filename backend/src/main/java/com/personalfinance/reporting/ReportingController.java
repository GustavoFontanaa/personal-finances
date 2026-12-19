package com.personalfinance.reporting;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/reports")
public class ReportingController {

    private final ReportingService reportingService;

    public ReportingController(ReportingService reportingService) {
        this.reportingService = reportingService;
    }

    @GetMapping("/monthly")
    public ReportingService.MonthlySummary monthlySummary(@RequestParam(required = false) String month) {
        return reportingService.getMonthlySummary(month);
    }

    @GetMapping("/trend")
    public List<ReportingService.MonthlyTrendPoint> trend(
            @RequestParam(defaultValue = "6") int months,
            @RequestParam(required = false) String endMonth
    ) {
        return reportingService.getTrend(months, endMonth);
    }
}
