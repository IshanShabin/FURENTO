package com.furniture.rental;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class FurnitureRentalApplication {

	public static void main(String[] args) {
		SpringApplication.run(FurnitureRentalApplication.class, args);
	}

}
