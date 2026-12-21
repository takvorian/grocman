package de.tiktak.grocman.setting.api;

import de.tiktak.grocman.setting.domain.SystemInfo;
import org.springframework.stereotype.Component;

/** Maps {@link SystemInfo} to its response. */
@Component
public class SystemInfoMapper {

    public SystemInfoResponse toResponse(SystemInfo info) {
        return new SystemInfoResponse(info.version(), info.database().productName(), info.database().productVersion(),
                info.serverTime(), info.defaultTimeZone().getId());
    }
}
