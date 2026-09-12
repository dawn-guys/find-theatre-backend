package com.dawnguys.findtheatre;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class FindTheatreApplication {

	public static void main(String[] args) {
		SpringApplication.run(FindTheatreApplication.class, args);
	}

}
