package rw.misic.parkingmanager.database.config;

import jakarta.persistence.EntityManagerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.transaction.PlatformTransactionManager;

import javax.sql.DataSource;

@Configuration
public class ParkingManagerReadConfig {

    @Bean(name = "parkingManagerReadDataSource")
    public DataSource parkingManagerReadDataSource(DatabaseProperties props) {
        DatabaseProperties.ParkingManager db = props.getParkingManager();
        return DatabaseBeanFactory.hikariDataSource(db.getRead(), db.getPoolNamePrefix() + "-read");
    }

    @Bean(name = "parkingManagerReadEntityManagerFactory")
    public LocalContainerEntityManagerFactoryBean parkingManagerReadEntityManagerFactory(
            @Qualifier("parkingManagerReadDataSource") DataSource dataSource,
            DatabaseProperties props
    ) {
        return DatabaseBeanFactory.entityManagerFactory(
                dataSource,
                props.getParkingManager().getRead(),
                "parking_manager_read"
        );
    }

    @Bean(name = "parkingManagerReadTransactionManager")
    public PlatformTransactionManager parkingManagerReadTransactionManager(
            @Qualifier("parkingManagerReadEntityManagerFactory") EntityManagerFactory emf
    ) {
        return new JpaTransactionManager(emf);
    }
}
