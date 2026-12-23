package bd.sentinelx.persistence;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import bd.sentinelx.persistence.config.DatabaseUrlParser;
import org.junit.jupiter.api.Test;

class DatabaseUrlParserTest {

    @Test
    void convertsSqlAlchemyPostgresUrlAndDropsOnlySchemaOption() {
        var settings = DatabaseUrlParser.parse(
                "postgresql://dbuser:p%40ss%2Bword@localhost:5432/sentinelx_db"
                        + "?sslmode=require&schema=public&application_name=sentinelx");

        assertEquals(
                "jdbc:postgresql://localhost:5432/sentinelx_db?sslmode=require&application_name=sentinelx",
                settings.jdbcUrl());
        assertEquals("dbuser", settings.username());
        assertEquals("p@ss+word", settings.password());
        assertTrue(settings.toString().contains("password=<redacted>"));
        assertFalse(settings.toString().contains("p@ss+word"));
    }

    @Test
    void acceptsPostgresAliasAndJdbcUrls() {
        assertEquals(
                "jdbc:postgresql://db.internal:5432/sentinelx",
                DatabaseUrlParser.parse("postgres://svc:pw@db.internal/sentinelx").jdbcUrl());
        assertEquals(
                "jdbc:postgresql://db.internal:5432/sentinelx",
                DatabaseUrlParser.parse("jdbc:postgresql://db.internal:5432/sentinelx").jdbcUrl());
    }

    @Test
    void acceptsH2JdbcUrlsForLocalDevelopment() {
        var settings = DatabaseUrlParser.parse("jdbc:h2:file:./sentinelx;MODE=PostgreSQL");

        assertEquals("jdbc:h2:file:./sentinelx;MODE=PostgreSQL", settings.jdbcUrl());
        assertEquals("sa", settings.username());
        assertEquals("", settings.password());
    }

    @Test
    void rejectsBlankOrNonPostgresDatabaseUrlsClearly() {
        assertThrows(IllegalArgumentException.class, () -> DatabaseUrlParser.parse(""));
        assertThrows(
                IllegalArgumentException.class,
                () -> DatabaseUrlParser.parse("sqlite:///sentinelx.db"));
    }
}
