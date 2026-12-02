package com.ssay.paylab.adminbff;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/** Backend-for-frontend of the admin console: roles, audit log, ops read API and assistant proxy. */
@SpringBootApplication
public class AdminBffApplication {

    public static void main(String[] args) {
        SpringApplication.run(AdminBffApplication.class, args);
    }
}
