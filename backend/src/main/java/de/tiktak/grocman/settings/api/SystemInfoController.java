package de.tiktak.grocman.settings.api;

import de.tiktak.grocman.security.domain.AuthenticatedEndpoint;
import de.tiktak.grocman.settings.domain.SystemInfoService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** System information (API-SYS). The health check is Spring Boot Actuator's {@code /actuator/health} (Q-NF-4). */
@RestController
@RequestMapping("/api/v1/system")
@Tag(name = "system")
public class SystemInfoController {

    private final SystemInfoService systemInfoService;
    private final SystemInfoMapper mapper;

    public SystemInfoController(SystemInfoService systemInfoService, SystemInfoMapper mapper) {
        this.systemInfoService = systemInfoService;
        this.mapper = mapper;
    }

    @GetMapping("/info")
    @AuthenticatedEndpoint
    @Operation(summary = "Application version, database product and version, server time, default time zone")
    public SystemInfoResponse getSystemInfo() {
        return mapper.toResponse(systemInfoService.systemInfo());
    }
}
