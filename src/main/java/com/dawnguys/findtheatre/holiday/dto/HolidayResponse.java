package com.dawnguys.findtheatre.holiday.dto;

import java.time.LocalDate;

public record HolidayResponse(
		LocalDate date,
		String name) {
}
