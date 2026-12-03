package rw.misic.parkingmanager.payment.config.database;

import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

@Configuration
@EnableJpaRepositories(
        basePackages = "rw.misic.parkingmanager.payment.repository.write.parking_manager",
        entityManagerFactoryRef = "parkingManagerWriteEntityManagerFactory",
        transactionManagerRef = "parkingManagerWriteTransactionManager"
)
public class PaymentWriteRepositoriesConfig {
}
