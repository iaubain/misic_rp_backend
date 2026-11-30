package rw.misic.parkingmanager.database.config;

import com.zaxxer.hikari.HikariDataSource;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;

import javax.sql.DataSource;
import java.util.Map;
import java.util.Properties;

final class DatabaseBeanFactory {

    private DatabaseBeanFactory() {
    }

    static HikariDataSource hikariDataSource(DatabaseProperties.Role role, String poolName) {
        HikariDataSource ds = new HikariDataSource();
        ds.setJdbcUrl(role.getUrl());
        ds.setUsername(role.getUsername());
        ds.setPassword(role.getPassword());
        if (hasText(role.getDriverClassName())) {
            ds.setDriverClassName(role.getDriverClassName());
        }
        ds.setPoolName(poolName);

        DatabaseProperties.Hikari h = role.getHikari();
        ds.setMinimumIdle(h.getMinimumIdle());
        ds.setMaximumPoolSize(h.getMaximumPoolSize());
        ds.setConnectionTimeout(h.getConnectionTimeoutMs());
        ds.setIdleTimeout(h.getIdleTimeoutMs());
        ds.setMaxLifetime(h.getMaxLifetimeMs());
        ds.setValidationTimeout(h.getValidationTimeoutMs());
        ds.setLeakDetectionThreshold(h.getLeakDetectionThresholdMs());
        ds.setInitializationFailTimeout(h.getInitializationFailTimeoutMs());
        if (hasText(h.getConnectionTestQuery())) {
            ds.setConnectionTestQuery(h.getConnectionTestQuery());
        }
        if (hasText(h.getSchema())) {
            ds.setSchema(h.getSchema());
        }
        return ds;
    }

    static LocalContainerEntityManagerFactoryBean entityManagerFactory(
            DataSource dataSource,
            DatabaseProperties.Role role,
            String persistenceUnitName
    ) {
        LocalContainerEntityManagerFactoryBean emf = new LocalContainerEntityManagerFactoryBean();
        emf.setDataSource(dataSource);
        emf.setPackagesToScan("rw.misic.parkingmanager");
        emf.setPersistenceUnitName(persistenceUnitName);
        emf.setJpaVendorAdapter(new HibernateJpaVendorAdapter());

        Properties jpaProps = new Properties();
        for (Map.Entry<String, String> e : role.getHibernate().entrySet()) {
            if (hasText(e.getValue())) {
                jpaProps.setProperty(e.getKey(), e.getValue());
            }
        }
        emf.setJpaProperties(jpaProps);
        return emf;
    }

    private static boolean hasText(String s) {
        return s != null && !s.isBlank();
    }
}
