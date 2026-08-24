package com.dawnguys.findtheatre.external.kopis;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class KopisSyncScheduler {

	private final KopisClient kopisClient;

}
