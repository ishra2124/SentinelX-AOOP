package bd.sentinelx.persistence.config;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import javax.sql.DataSource;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class PersistenceConfiguration {

    private static final String DEFAULT_LOCAL_DATABASE_URL =
            "jdbc:h2:file:./sentinelx;MODE=PostgreSQL;DB_CLOSE_ON_EXIT=FALSE";
    private static final String DEFAULT_POSTGRES_DATABASE_URL = "postgresql://localhost:5432/sentinelx_db";

    @Bean
    @ConditionalOnMissingBean(DataSource.class)
    DataSource dataSource(Environment environment) {
        String defaultDatabaseUrl = environment.acceptsProfiles(Profiles.of("local"))
                ? DEFAULT_LOCAL_DATABASE_URL
                : DEFAULT_POSTGRES_DATABASE_URL;
        String databaseUrl = environment.getProperty("DATABASE_URL", defaultDatabaseUrl);
        DatabaseUrlParser.ConnectionSettings settings = DatabaseUrlParser.parse(databaseUrl);

        HikariConfig hikari = new HikariConfig();
        hikari.setJdbcUrl(settings.jdbcUrl());
        if (settings.username() != null) {
            hikari.setUsername(settings.username());
            hikari.setPassword(settings.password());
        }
        hikari.setMaximumPoolSize(10);
        hikari.setMinimumIdle(0);
        hikari.setConnectionTimeout(3_000);
        hikari.setInitializationFailTimeout(3_000);
        hikari.setPoolName(settings.jdbcUrl().startsWith("jdbc:h2:")
                ? "sentinelx-h2"
                : "sentinelx-postgresql");
        return new HikariDataSource(hikari);
    }
}
