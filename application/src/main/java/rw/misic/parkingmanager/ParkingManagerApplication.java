package rw.misic.parkingmanager;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cache.annotation.EnableCaching;

@SpringBootApplication
@EnableCaching
public class ParkingManagerApplication {

    public static void main(String[] args) {
        SpringApplication.run(ParkingManagerApplication.class, args);
    }

}
