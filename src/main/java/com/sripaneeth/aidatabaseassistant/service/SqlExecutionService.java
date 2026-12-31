package com.sripaneeth.aidatabaseassistant.service;

import com.sripaneeth.aidatabaseassistant.exception.SqlExecutionException;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

@Service
public class SqlExecutionService {

    private final JdbcTemplate jdbcTemplate;

    public SqlExecutionService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public List<Map<String, Object>> executeQuery(String sql) {

        try {

            return jdbcTemplate.queryForList(sql);

        } catch (DataAccessException e) {

            throw new SqlExecutionException(
                    "Failed to execute the SQL query",
                    e
            );
        }
    }
}