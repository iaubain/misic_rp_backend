package rw.misic.parkingmanager.operations.config.database;

import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

@Configuration
@EnableJpaRepositories(
        basePackages = "rw.misic.parkingmanager.operations.repository.write.parking_manager",
        entityManagerFactoryRef = "parkingManagerWriteEntityManagerFactory",
        transactionManagerRef = "parkingManagerWriteTransactionManager"
)
public class ParkingOperationsWriteRepositoriesConfig {
}
