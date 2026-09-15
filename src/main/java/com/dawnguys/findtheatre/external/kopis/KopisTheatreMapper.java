package com.dawnguys.findtheatre.external.kopis;

import com.dawnguys.findtheatre.external.kopis.dto.KopisFacilityDetailItem;
import com.dawnguys.findtheatre.theatre.Theatre;

public final class KopisTheatreMapper {

    private KopisTheatreMapper() {
    }

    public static Theatre toNewEntity(KopisFacilityDetailItem detail, String sido, String gugun) {
        return Theatre.builder()
                .kopisId(detail.getMt10id())
                .name(blankToNull(detail.getFacilityName()))
                .sido(sido)
                .gugun(gugun)
                .address(blankToNull(detail.getAddress()))
                .latitude(parseCoordinate(detail.getLatitude()))
                .longitude(parseCoordinate(detail.getLongitude()))
                .telno(blankToNull(detail.getTelno()))
                .websiteUrl(blankToNull(detail.getWebsiteUrl()))
                .build();
    }

    public static void applyFacilityDetails(Theatre theatre, KopisFacilityDetailItem detail, String sido, String gugun) {
        theatre.updateFacilityDetails(
                sido,
                gugun,
                blankToNull(detail.getAddress()),
                parseCoordinate(detail.getLatitude()),
                parseCoordinate(detail.getLongitude()),
                blankToNull(detail.getTelno()),
                blankToNull(detail.getWebsiteUrl()));
    }

    private static Double parseCoordinate(String value) {
        String trimmed = blankToNull(value);
        return trimmed != null ? Double.parseDouble(trimmed) : null;
    }

    private static String blankToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
