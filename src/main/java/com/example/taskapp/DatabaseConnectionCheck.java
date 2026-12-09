package com.example.taskapp;

import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
@Profile("db-check")
public class DatabaseConnectionCheck implements CommandLineRunner {

    private final JdbcTemplate jdbcTemplate;

    public DatabaseConnectionCheck(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void run(String... args) {
        String database = jdbcTemplate.queryForObject(
                "SELECT DATABASE()", String.class);

        if (!"taskapp".equals(database)) {
            throw new IllegalStateException("想定外の接続先: " + database);
        }

        System.out.println("DB_CONNECTION_OK: " + database);
    }
}