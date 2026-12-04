package com.hackcamp.data_quality_sentinel.controller;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class DatabaseTestController {

    private final JdbcTemplate jdbcTemplate;

    public DatabaseTestController(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @GetMapping("/api/database-test")
    public String testDatabase() {

        String result = jdbcTemplate.queryForObject(
            "SELECT 'MySQL connection successful!'",
            String.class
        );

        return result;
    }
}