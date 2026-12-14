package rw.misic.parkingmanager.filemanager.config.database;

import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

@Configuration
@EnableJpaRepositories(
        basePackages = "rw.misic.parkingmanager.filemanager.repository.read.parking_manager",
        entityManagerFactoryRef = "parkingManagerReadEntityManagerFactory",
        transactionManagerRef = "parkingManagerReadTransactionManager"
)
public class FileManagerReadRepositoriesConfig {
}
