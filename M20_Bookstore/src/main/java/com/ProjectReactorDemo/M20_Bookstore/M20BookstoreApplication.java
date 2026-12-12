package com.ProjectReactorDemo.M20_Bookstore;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.data.r2dbc.config.EnableR2dbcAuditing;

@SpringBootApplication
@EnableR2dbcAuditing
public class M20BookstoreApplication {

    public static void main(String[] args) {
        SpringApplication.run(M20BookstoreApplication.class, args);
    }

}
