package rw.misic.parkingmanager.tariff.config.database;

import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

@Configuration
@EnableJpaRepositories(
        basePackages = "rw.misic.parkingmanager.tariff.repository.read.parking_manager",
        entityManagerFactoryRef = "parkingManagerReadEntityManagerFactory",
        transactionManagerRef = "parkingManagerReadTransactionManager"
)
public class TariffReadRepositoriesConfig {
}
