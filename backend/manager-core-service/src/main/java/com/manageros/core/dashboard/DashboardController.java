package com.manageros.core.dashboard;

import com.manageros.core.common.security.CurrentUser;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/dashboard")
@Tag(name = "Dashboard")
public class DashboardController {

    private final DashboardService service;

    public DashboardController(DashboardService service) {
        this.service = service;
    }

    @GetMapping
    public DashboardService.DashboardResponse dashboard() {
        return service.dashboard(CurrentUser.id());
    }

    @GetMapping("/briefing")
    public DashboardService.BriefingResponse briefing() {
        return service.briefing(CurrentUser.id());
    }
}
