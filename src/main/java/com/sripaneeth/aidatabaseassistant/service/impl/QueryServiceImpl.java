package com.sripaneeth.aidatabaseassistant.service.impl;

import com.sripaneeth.aidatabaseassistant.dto.QueryRequest;
import com.sripaneeth.aidatabaseassistant.dto.QueryResponse;
import com.sripaneeth.aidatabaseassistant.service.GeminiService;
import com.sripaneeth.aidatabaseassistant.service.QueryService;
import com.sripaneeth.aidatabaseassistant.service.SqlExecutionService;
import com.sripaneeth.aidatabaseassistant.service.SqlValidationService;
import org.springframework.stereotype.Service;

@Service
public class QueryServiceImpl implements QueryService {

    private final GeminiService geminiService;
    private final SqlValidationService sqlValidationService;
    private final SqlExecutionService sqlExecutionService;

    public QueryServiceImpl(
            GeminiService geminiService,
            SqlValidationService sqlValidationService,
            SqlExecutionService sqlExecutionService
    ) {
        this.geminiService = geminiService;
        this.sqlValidationService = sqlValidationService;
        this.sqlExecutionService = sqlExecutionService;
    }

    @Override
    public QueryResponse process(QueryRequest request) {

        String prompt = """
                You are a MySQL SQL query generator.

                Generate a SQL query based on the user's request.

                Available database schema:

                Table: students

                Columns:
                - id: BIGINT, primary key
                - name: VARCHAR
                - email: VARCHAR
                - department: VARCHAR
                - year: INTEGER
                - marks: DOUBLE


                Table: courses

                Columns:
                - id: BIGINT, primary key
                - course_name: VARCHAR
                - credits: INTEGER


                Table: enrollments

                Columns:
                - id: BIGINT, primary key
                - student_id: BIGINT, foreign key referencing students.id
                - course_id: BIGINT, foreign key referencing courses.id


                Relationships:
                - enrollments.student_id -> students.id
                - enrollments.course_id -> courses.id


                Rules:
                1. Use only the available tables, columns, and relationships.
                2. Generate valid MySQL SQL.
                3. Return ONLY the SQL query.
                4. Do not provide explanations.
                5. Do not use Markdown or code blocks.
                6. If the user's request cannot be answered using the available
                   tables, columns, and relationships, return exactly:
                   UNSUPPORTED_QUERY
                7. Do not guess, assume, or substitute one table for another.

                User request:
                """ + request.getQuery();

        long geminiStart = System.currentTimeMillis();

        String generatedSql = geminiService.generateResponse(prompt);

        long geminiEnd = System.currentTimeMillis();

        System.out.println(
                "Gemini API took: " + (geminiEnd - geminiStart) + " ms"
        );

        QueryResponse queryResponse = new QueryResponse();

        // Handle unsupported requests
        if ("UNSUPPORTED_QUERY".equalsIgnoreCase(generatedSql.trim())) {

            queryResponse.setGeneratedSql(generatedSql);
            queryResponse.setValid(false);
            queryResponse.setData(null);
            queryResponse.setMessage(
                    "The requested information is not available in the database."
            );

            return queryResponse;
        }

        queryResponse.setGeneratedSql(generatedSql);

        long validationStart = System.currentTimeMillis();

        queryResponse.setValid(
                sqlValidationService.isValidSelectQuery(generatedSql)
        );

        long validationEnd = System.currentTimeMillis();

        System.out.println(
                "SQL Validation took: "
                        + (validationEnd - validationStart) + " ms"
        );

        if (!queryResponse.isValid()) {

            queryResponse.setMessage("Generated SQL is not valid or safe");

        } else {

            try {

                long executionStart = System.currentTimeMillis();

                queryResponse.setData(
                        sqlExecutionService.executeQuery(
                                queryResponse.getGeneratedSql()
                        )
                );

                long executionEnd = System.currentTimeMillis();

                System.out.println(
                        "SQL Execution took: "
                                + (executionEnd - executionStart) + " ms"
                );

                queryResponse.setMessage("Query executed successfully");

            } catch (Exception e) {

                queryResponse.setValid(false);
                queryResponse.setData(null);
                queryResponse.setMessage("Failed to execute the SQL query");
            }
        }

        return queryResponse;
    }
}