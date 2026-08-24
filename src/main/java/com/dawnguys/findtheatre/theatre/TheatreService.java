package com.dawnguys.findtheatre.theatre;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class TheatreService {

	private final TheatreRepository theatreRepository;

}
