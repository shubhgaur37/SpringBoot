package com.ProjectReactorDemo.M20_Bookstore;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.data.r2dbc.config.EnableR2dbcAuditing;

@SpringBootApplication

// Enables the Spring Data R2DBC auditing infrastructure.
// Registers auditing callbacks that automatically populate fields
// annotated with @CreatedDate and @LastModifiedDate.
//
// These callbacks are executed before the entity is converted
// into a database record and persisted to the database.
//
// Without enabling auditing, @CreatedDate and @LastModifiedDate
// alone do not automatically populate the timestamps.
//
// Auditing operates at the application level, rather than
// relying on the database to generate timestamps.
@EnableR2dbcAuditing
public class M20BookstoreApplication {

	public static void main(String[] args) {
		SpringApplication.run(M20BookstoreApplication.class, args);
	}

}