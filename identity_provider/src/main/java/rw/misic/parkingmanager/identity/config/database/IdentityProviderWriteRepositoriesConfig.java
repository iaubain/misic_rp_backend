package rw.misic.parkingmanager.identity.config.database;

import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

@Configuration
@EnableJpaRepositories(
        basePackages = "rw.misic.parkingmanager.identity.repository.write.parking_manager",
        entityManagerFactoryRef = "parkingManagerWriteEntityManagerFactory",
        transactionManagerRef = "parkingManagerWriteTransactionManager"
)
public class IdentityProviderWriteRepositoriesConfig {
}
