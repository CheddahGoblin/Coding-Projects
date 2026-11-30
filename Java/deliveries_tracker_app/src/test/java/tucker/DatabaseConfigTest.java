package tucker;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Unit tests for DatabaseConfig (turns the DATABASE_URL text into JDBC connection settings). */
class DatabaseConfigTest {

    @Test
    void fromUri_readsHostPortDatabaseUserAndPassword_andRequiresSsl() {
        DatabaseConfig c = DatabaseConfig.fromUri("postgresql://postgres:secret@db.example.supabase.co:5432/postgres");
        assertEquals("jdbc:postgresql://db.example.supabase.co:5432/postgres?sslmode=require", c.jdbcUrl());
        assertEquals("postgres", c.username());
        assertEquals("secret", c.password());
    }

    @Test
    void fromUri_withoutPortOrDatabase_usesDefaults_andKeepsAnExistingSslmode() {
        DatabaseConfig plain = DatabaseConfig.fromUri("postgres://me:pw@host.example.com");
        assertEquals("jdbc:postgresql://host.example.com:5432/postgres?sslmode=require", plain.jdbcUrl());

        DatabaseConfig custom = DatabaseConfig.fromUri("postgresql://me:pw@host.example.com:6543/mydb?sslmode=disable");
        assertEquals("jdbc:postgresql://host.example.com:6543/mydb?sslmode=disable", custom.jdbcUrl());
    }

    @Test
    void fromUri_decodesPercentEncodedPasswords() {
        DatabaseConfig c = DatabaseConfig.fromUri("postgresql://me:p%40ss%3Aword@host.example.com/postgres");
        assertEquals("p@ss:word", c.password());
    }

    @Test
    void fromUri_rejectsEmptyOrWrongSchemeOrMissingParts() {
        for (String bad : new String[] { null, "", "   ", "mysql://me:pw@host/db", "postgresql://host.example.com/db",
                "postgresql://me@host.example.com/db", "postgresql://me:@host.example.com/db" }) {
            assertThrows(IllegalArgumentException.class, () -> DatabaseConfig.fromUri(bad), "input: " + bad);
        }
    }

    @Test
    void toString_neverRevealsThePassword() {
        DatabaseConfig c = DatabaseConfig.fromUri("postgresql://me:topsecret@host.example.com/postgres");
        assertFalse(c.toString().contains("topsecret"));
        assertTrue(c.toString().contains("me"));
    }
}
