package rw.misic.parkingmanager.database.config;

import jakarta.persistence.EntityManagerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.transaction.PlatformTransactionManager;

import javax.sql.DataSource;

@Configuration
public class ParkingManagerWriteConfig {

    @Primary
    @Bean(name = "parkingManagerWriteDataSource")
    public DataSource parkingManagerWriteDataSource(DatabaseProperties props) {
        DatabaseProperties.ParkingManager db = props.getParkingManager();
        return DatabaseBeanFactory.hikariDataSource(db.getWrite(), db.getPoolNamePrefix() + "-write");
    }

    @Primary
    @Bean(name = "parkingManagerWriteEntityManagerFactory")
    public LocalContainerEntityManagerFactoryBean parkingManagerWriteEntityManagerFactory(
            @Qualifier("parkingManagerWriteDataSource") DataSource dataSource,
            DatabaseProperties props
    ) {
        return DatabaseBeanFactory.entityManagerFactory(
                dataSource,
                props.getParkingManager().getWrite(),
                "parking_manager_write"
        );
    }

    @Primary
    @Bean(name = "parkingManagerWriteTransactionManager")
    public PlatformTransactionManager parkingManagerWriteTransactionManager(
            @Qualifier("parkingManagerWriteEntityManagerFactory") EntityManagerFactory emf
    ) {
        return new JpaTransactionManager(emf);
    }
}
