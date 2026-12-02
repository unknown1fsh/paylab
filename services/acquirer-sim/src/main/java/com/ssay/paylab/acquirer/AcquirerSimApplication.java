package com.ssay.paylab.acquirer;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/** Two configurable bank simulators (acq-a, acq-b) with 3DS ACS, settlement files and chargebacks. */
@SpringBootApplication
public class AcquirerSimApplication {

    public static void main(String[] args) {
        SpringApplication.run(AcquirerSimApplication.class, args);
    }
}
