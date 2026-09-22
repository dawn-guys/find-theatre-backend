package com.dawnguys.findtheatre.performance.dto;

import java.util.List;

public record AreaResponse(
        String sido,
        List<String> districts
) {
}