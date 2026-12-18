package de.tiktak.grocman.settings.api;

import de.tiktak.grocman.settings.domain.SystemInfo;
import org.springframework.stereotype.Component;

/** Maps {@link SystemInfo} to its response. */
@Component
public class SystemInfoMapper {

    public SystemInfoResponse toResponse(SystemInfo info) {
        return new SystemInfoResponse(info.version(), info.database().productName(), info.database().productVersion(),
                info.serverTime(), info.defaultTimeZone().getId());
    }
}
