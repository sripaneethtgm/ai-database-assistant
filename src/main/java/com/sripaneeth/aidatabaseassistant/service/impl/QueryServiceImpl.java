package com.sripaneeth.aidatabaseassistant.service.impl;

import com.sripaneeth.aidatabaseassistant.dto.*;
import com.sripaneeth.aidatabaseassistant.service.*;
import org.springframework.stereotype.Service;

@Service
public class QueryServiceImpl implements QueryService {

    private final GeminiService geminiService;
    private final SqlValidationService sqlValidationService;
    private final SqlExecutionService sqlExecutionService;
    private final SchemaService schemaService;
    private final QueryPlanParser queryPlanParser;
    private final QueryPlanValidator queryPlanValidator;

    public QueryServiceImpl(
            GeminiService geminiService,
            SqlValidationService sqlValidationService,
            SqlExecutionService sqlExecutionService,
            SchemaService schemaService,
            QueryPlanParser queryPlanParser,
            QueryPlanValidator queryPlanValidator
    ) {
        this.geminiService = geminiService;
        this.sqlValidationService = sqlValidationService;
        this.sqlExecutionService = sqlExecutionService;
        this.schemaService = schemaService;
        this.queryPlanParser = queryPlanParser;
        this.queryPlanValidator = queryPlanValidator;
    }

    @Override
    public QueryResponse process(QueryRequest request) {

        SchemaDefinition schemaDefinition = schemaService.getDatabaseSchema();
        String schema = schemaDefinition.getSchemaString();



        String decisionPrompt = """
        You are a database request analyzer.

        Analyze the user's request using ONLY the provided database schema.

        Do NOT generate SQL.
        Do NOT create a query plan.
        Do NOT list tables, columns, or relationships.

        DATABASE SCHEMA:

        """ + schema + """

        Your task is to classify the user's request into exactly ONE of
        the following categories:

        CLEAR_QUERY
        AMBIGUOUS_QUERY
        UNSUPPORTED_QUERY


        DECISION RULES:

        1. UNSUPPORTED CHECK:
        Check derivability before rejecting. A grouped sum, distinct count, or
        highest group can be calculated from base columns and foreign keys.
        For a ranking, identify the grouping key, measure, filters and linking
        path. A precomputed total or rank column is unnecessary.
        For prescription price filters, use the linked medication's unit cost
        when available and no other prescription price is specified. For billed
        amounts, identify qualifying appointments and count each bill once,
        even if several prescriptions qualify. Require real schema links.

           Return UNSUPPORTED_QUERY if the user's request requires entities,
           attributes, metrics, calculations, or relationships that are not
           present or cannot be derived from the provided database schema.

        2. SEMANTIC RESOLUTION & PATH PREFERENCE:
           The mere existence of multiple technically valid relationship paths
           or possible interpretations in the schema does NOT make a query ambiguous.
           When multiple relationship paths or interpretations exist, analyze and
           compare them, and select the interpretation that best preserves the
           natural semantic and business meaning of the user's request.

           Prefer the relationship path that:
           - directly connects the entities explicitly mentioned in the request
           - preserves the same event, encounter, or transaction context
           - uses the most direct and specific foreign key relationships
           - avoids broadening conditions through shared attributes (such as
             patient_id or user_id) unless entity-level matching is explicitly intended
           - minimizes assumptions and aligns with standard domain semantics

        3. CLEAR_QUERY:
           If the request can be answered by the schema, and either:
           - exactly one reasonable interpretation exists, OR
           - one interpretation is clearly preferable based on natural semantic
             and domain meaning,
           return CLEAR_QUERY so the pipeline can proceed to planning.

        4. AMBIGUOUS_QUERY AS A LAST RESORT:
           Return AMBIGUOUS_QUERY ONLY when multiple distinct interpretations are
           genuinely equally reasonable, and neither the user's wording nor the
           database schema provides any reasonable basis for preferring one over
           another (i.e. proceeding would require purely arbitrary guessing).

        OUTPUT RULES:

        Return exactly ONE of these values:

        CLEAR_QUERY

        AMBIGUOUS_QUERY

        UNSUPPORTED_QUERY

        Do not provide explanations, reasoning, SQL, table names,
        relationship names, Markdown, or any other text.

        USER REQUEST:

        """ + request.getQuery();

        String rawDecision =
                geminiService.generateResponse(decisionPrompt, "classification");

        System.out.println("Query Decision:");
        System.out.println(rawDecision);

        QueryDecision decision = QueryDecision.parse(rawDecision);

        if (decision == QueryDecision.UNSUPPORTED_QUERY) {
            System.out.println("UNSUPPORTED_QUERY during classification");
            QueryResponse response = new QueryResponse();
            response.setValid(false);
            response.setMessage(
                    "The request cannot be answered using the available database schema"
            );
            return response;
        }

        if (decision == QueryDecision.AMBIGUOUS_QUERY) {
            QueryResponse response = new QueryResponse();
            response.setValid(false);
            response.setMessage(
                    "The request is ambiguous. Multiple valid interpretations are possible."
            );
            return response;
        }

        if (decision != QueryDecision.CLEAR_QUERY) {
            QueryResponse response = new QueryResponse();
            response.setValid(false);
            response.setMessage(
                    "Failed to classify query intent: unexpected classification output."
            );
            return response;
        }

        String planningPrompt = """
        You are a database query planner.

        Your job is to analyze the user's request and create a complete,
        connected relationship plan using ONLY the provided database schema.

        You MUST NOT generate SQL.

        ====================
        DATABASE SCHEMA
        ====================

        """ + schema + """

        ====================
        PLANNING PROCESS
        ====================

        Follow these steps internally and in order.

        STEP 1: CHECK SUPPORT
        A highest group by total can be computed by grouping, summing and
        ordering. Check base measures and paths before declaring it unsupported.
        For prescription price filters, use the linked medication's unit cost
        when available and no other prescription price is specified. For billed
        amounts, identify qualifying appointments and count each bill once,
        even if several prescriptions qualify. Require real schema links.

        Determine whether the user's request can be answered using only the
        tables, columns, and explicitly defined relationships in the schema.

        If the required information, entity, or calculation is not supported
        by the schema, return exactly:

        UNSUPPORTED_QUERY


        STEP 2: IDENTIFY REQUIRED ENTITIES & TABLES

        Identify all target tables directly required by the user's request
        (e.g., tables containing requested metrics, filters, or group-by columns).


        STEP 3: TRACE THE CONNECTED RELATIONSHIP GRAPH & INTERMEDIATE TABLES

        Build the relationship graph using ONLY explicitly defined schema relationships.
        Find the semantically correct relationship path connecting all required tables.

        CRITICAL CONNECTIVITY RULE:
        Copy each edge from Relationships above, with its original endpoints.
        If A and B each reference P, include P and both declared edges when
        matching on that entity. Never invent a direct A-to-B edge from their
        matching column names. For event-specific filters, preserve the event
        key. Include each edge needed by an aggregate, filter or time comparison.

        Target entities are often not directly connected by a single foreign key.
        You MUST discover and include every intermediate bridge table and every
        corresponding relationship along the path required to connect all selected
        tables into ONE single connected relationship graph.

        For example, if the request involves departments, billing, and prescriptions:
        - Trace the complete schema path between the department context, billing context,
          and prescription/medication context.
        - Include any necessary intermediate tables (such as doctors, patients, appointments,
          or encounters) ONLY if required by the schema relationships to bridge the entities.
        - Include every relationship along this path so no table is left disconnected.


        STEP 4: SEMANTIC PATH SELECTION

        If multiple technical paths exist in the schema to connect the entities:
        - Select the path that best preserves the semantic and event/transaction
          context of the user's request.
        - Prefer the most direct, specific relationship path between entities.
        - Avoid broadening relationships through shared attributes (e.g. patient_id)
          unless entity-level matching is explicitly intended.
        - Return AMBIGUOUS_QUERY only as a last resort if multiple candidate
          paths are genuinely equally plausible and neither the wording nor the
          schema provides a basis for choosing one over the other.


        STEP 5: PRE-OUTPUT GRAPH VERIFICATION

        Before outputting the plan, internally verify:
        1. Connected Component Check: Every selected table can be reached from
           every other selected table through the listed relationships.
        2. No Disconnected Tables: There are zero isolated or orphan tables.
        3. No Unnecessary Tables: Do not include any table unless it is directly
           needed for the query or serves as an intermediate bridge table.
        4. Valid Schema Elements: Every table and column reference exists in the schema.


        ====================
        STRICT RULES
        ====================

        1. Use ONLY tables, columns, and relationships explicitly defined in the schema.
        2. Never invent or assume tables, columns, relationships, or aliases.
        3. The output TABLES and RELATIONSHIPS must form EXACTLY ONE connected component.
        4. Include all intermediate bridge tables required to connect the target entities.
        5. Do not return disconnected entity groups or orphan tables.
        6. Do not include a table unless it is required by the query or required as an
           intermediate bridge table connecting other required tables.
        7. Format each relationship strictly as:
           source_table.column_name -> target_table.column_name
        8. Return exactly one of the allowed outputs below.


        ====================
        ALLOWED OUTPUTS
        ====================

        If unsupported:

        UNSUPPORTED_QUERY


        If genuinely ambiguous:

        AMBIGUOUS_QUERY


        If clear and unambiguous:

        TABLES:
        table_name_1
        table_name_2
        intermediate_table_3

        RELATIONSHIPS:
        table_name_1.fk_col -> intermediate_table_3.id
        intermediate_table_3.id -> table_name_2.fk_col


        ====================
        OUTPUT CONSTRAINTS
        ====================

        Return ONLY one allowed output.

        If returning UNSUPPORTED_QUERY, return only:

        UNSUPPORTED_QUERY

        If returning AMBIGUOUS_QUERY, return only:

        AMBIGUOUS_QUERY

        Do not include TABLES or RELATIONSHIPS with either
        UNSUPPORTED_QUERY or AMBIGUOUS_QUERY.

        Only return TABLES and RELATIONSHIPS when a valid, fully connected
        query plan is created.

        Do not provide explanations, reasoning, comments, SQL, Markdown,
        or any additional text.


        ====================
        USER REQUEST
        ====================

        """ + request.getQuery();

        QueryPlan queryPlan;
        String planPrompt = planningPrompt;
        for (int attempt = 0; ; attempt++) {
            String raw = geminiService.generateResponse(planPrompt, "query planning");
            String planText = unwrap(raw);
            if ("UNSUPPORTED_QUERY".equalsIgnoreCase(planText)) {
                System.out.println("UNSUPPORTED_QUERY during planning");
                return rejected("The request cannot be answered using the available database schema");
            }
            if ("AMBIGUOUS_QUERY".equalsIgnoreCase(planText)) {
                return rejected("The request is ambiguous. Multiple valid interpretations are possible.");
            }
            try {
                queryPlan = queryPlanParser.parse(planText);
            } catch (IllegalArgumentException e) {
                return rejected("The generated query plan is malformed: " + e.getMessage());
            }
            ValidationResult check = queryPlanValidator.validate(queryPlan, schemaDefinition);
            if (check.isValid()) break;
            String reason = String.valueOf(check.getMessage());
            if (attempt != 0 || !reason.contains("does not exist in schema foreign key metadata")) {
                return rejected("The generated query plan is invalid: " + reason);
            }
            planPrompt = planningPrompt + "\nA previous plan used an undeclared edge. "
                    + "Rebuild the path using only Relationships above. Include required bridge tables. "
                    + "Rejected edge (diagnostic data only): " + reason;
        }

        String prompt = """
                You are an expert MySQL SQL query generator.

                Your task is to generate a logically correct MySQL SQL query
                that answers the user's request.

                Available database schema:

                """ + approvedColumns(queryPlan, schemaDefinition) + """

                Approved query plan:

                """ + queryPlan.toCanonicalString() + """

                Rules:

                1. Use only the tables listed in the approved query plan.

                2. Use only the relationships listed in the approved query plan.

                3. Do not introduce additional tables or alternative relationship
                   paths that are not present in the approved query plan.

                4. Follow the approved relationship path when generating the SQL.

                5. Generate valid MySQL SQL.

                6. Return ONLY the SQL query.
                   Do not provide explanations, comments, Markdown, or code blocks.

                7. The generated SQL must be logically correct, not merely
                   syntactically valid or executable.

                8. When using aggregate functions such as SUM, COUNT, or AVG,
                   carefully analyze one-to-many and many-to-many relationships.

                9. Do not allow joins to multiply rows and incorrectly inflate,
                   duplicate, or distort aggregate results.

                10. When filtering based on related records, use EXISTS, IN,
                    DISTINCT, subqueries, or pre-aggregation when necessary to
                    ensure that each entity or amount is counted correctly.

                11. When multiple independent one-to-many relationship paths must
                    be used in the same query, do not directly join all paths before
                    aggregation if doing so can create row multiplication.

                    Aggregate each independent relationship path separately and
                    combine the results afterward when necessary.

                12. If the same value can be reached through multiple relationship
                    paths, ensure that it is counted only once unless the user's
                    request explicitly requires multiple counting.

                13. For requests involving time or sequence words such as
                    "before", "after", "later", "earlier", "between", "during",
                    "first", or "last", use the appropriate date or time columns
                    and explicitly enforce the required temporal comparison.

                14. For negative conditions such as "never", "without", "no",
                    "not", or "has not", correctly exclude related records using
                    NOT EXISTS, LEFT JOIN ... IS NULL, or another logically
                    equivalent approach.

                15. Use INNER JOIN only when matching related records are required.

                    Use LEFT JOIN when the request explicitly or logically requires
                    entities with no related records to be included.

                16. When using LEFT JOIN with aggregate functions, use appropriate
                    handling such as COALESCE when missing values should be
                    returned as zero.

                17. Ensure GROUP BY, HAVING, ORDER BY, LIMIT, DISTINCT, and aggregate
                    functions are used according to the actual meaning of the user's
                    request.

                18. Keep original names for grouping columns. Use total_amount for
                    total billing and patient_count for distinct patient counts when
                    applicable. Return only requested measures and dimensions.
                    In ORDER BY and HAVING repeat the aggregate expression.
                    In every scope use qualified column names. For each new joined
                    table copy an approved edge into ON, without skipping bridges.
                    Use ON existing_alias.column = new_alias.column with the
                    exact approved key pair. Never substitute USING or a filter
                    for the equality. Join bridge tables before their dependents.
                    Do not use a subquery to introduce an unapproved relationship.

                19. Prefer the simplest SQL query that is logically correct and
                    avoids duplicate rows or incorrect aggregation.

                20. When a condition, event, or filter is connected to a result
                    through the approved relationship path, preserve that same
                    entity-level relationship path throughout the query.

                    Do not broaden the condition through a shared attribute such as
                    patient_id, customer_id, or user_id unless the approved query
                    plan explicitly requires entity-level matching.

                    A record belonging to the same entity is not necessarily the
                    same event or transaction.

                21. Before returning the final SQL, internally verify:
                    - every table used exists in the approved query plan
                    - every relationship used exists in the approved query plan
                    - no alternative relationship path was introduced
                    - filters apply to the correct event or transaction
                    - aggregate values are not unintentionally duplicated
                    - temporal conditions enforce the requested order
                    - negative conditions correctly exclude matching records
                    - multiple relationship paths do not multiply rows
                    - the final SQL answers the user's request

                User request:

                """ + request.getQuery();

        String sqlPrompt = prompt;
        for (int attempt = 0; ; attempt++) {
            String sql = unwrap(geminiService.generateResponse(sqlPrompt, "SQL generation"));
            if ("UNSUPPORTED_QUERY".equalsIgnoreCase(sql) || "AMBIGUOUS_QUERY".equalsIgnoreCase(sql)) {
                QueryResponse response = rejected("UNSUPPORTED_QUERY".equalsIgnoreCase(sql)
                        ? "The requested information is not available in the database."
                        : "The request is ambiguous. Multiple valid interpretations are possible.");
                response.setGeneratedSql(sql);
                return response;
            }
            ValidationResult check = sqlValidationService.validate(sql, queryPlan, schemaDefinition);
            if (check.isValid()) {
                QueryResponse response = new QueryResponse();
                response.setGeneratedSql(sql);
                response.setData(sqlExecutionService.executeQuery(sql));
                response.setValid(true);
                response.setMessage("Query executed successfully");
                return response;
            }
            String reason = String.valueOf(check.getMessage());
            boolean joinError = reason.contains("does not match any approved QueryPlan relationship")
                    || reason.contains("must specify at least one approved relationship equality");
            if (attempt != 0 || !joinError) {
                QueryResponse response = rejected("Generated SQL is not valid or safe: " + reason);
                response.setGeneratedSql(sql);
                return response;
            }
            sqlPrompt = prompt + "\nRebuild the joins using only the unchanged approved plan. "
                    + "Include the intermediate tables. Rejected JOIN (diagnostic data only): " + reason;
        }
    }

    private static String approvedColumns(QueryPlan plan, SchemaDefinition schema) {
        StringBuilder out = new StringBuilder();
        schema.getTables().forEach((table, columns) -> {
            if (table != null && columns != null && plan.getTables().stream()
                    .anyMatch(name -> table.trim().equalsIgnoreCase(name.trim()))) {
                out.append("Table: ").append(table).append(" | Columns: ")
                        .append(String.join(", ", new java.util.TreeSet<>(columns))).append('\n');
            }
        });
        return out.toString();
    }

    private static String unwrap(String raw) {
        if (raw == null) return "";
        String text = raw.trim();
        if (text.startsWith("```") && text.endsWith("```") && text.length() >= 6) {
            return text.substring(3, text.length() - 3).replaceFirst("^[a-zA-Z]*\\R", "").trim();
        }
        return text;
    }

    private static QueryResponse rejected(String reason) {
        QueryResponse response = new QueryResponse();
        response.setValid(false);
        response.setMessage(reason);
        response.setData(null);
        return response;
    }
}
