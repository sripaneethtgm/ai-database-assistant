package com.sripaneeth.aidatabaseassistant.service;

import com.sripaneeth.aidatabaseassistant.dto.*;
import com.sripaneeth.aidatabaseassistant.service.impl.QueryServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class QueryServiceImplTest {

    @Mock
    private GeminiService geminiService;

    @Mock
    private SchemaService schemaService;

    @Mock
    private SqlExecutionService sqlExecutionService;

    @Spy
    private QueryPlanParser queryPlanParser = new QueryPlanParser();

    @Spy
    private QueryPlanValidator queryPlanValidator = new QueryPlanValidator();

    @Spy
    private SqlValidationService sqlValidationService = new SqlValidationService();

    @InjectMocks
    private QueryServiceImpl queryService;

    private SchemaDefinition sampleSchema;

    @BeforeEach
    void setUp() {
        Map<String, Set<String>> tables = new HashMap<>();
        tables.put("patients", Set.of("id", "name", "age", "doctor_id"));
        tables.put("doctors", Set.of("id", "name", "specialty"));
        tables.put("appointments", Set.of("id", "patient_id", "doctor_id", "appointment_date"));

        Set<RelationshipDTO> fks = new HashSet<>();
        fks.add(new RelationshipDTO("patients", "doctor_id", "doctors", "id"));
        fks.add(new RelationshipDTO("appointments", "patient_id", "patients", "id"));
        fks.add(new RelationshipDTO("appointments", "doctor_id", "doctors", "id"));

        sampleSchema = new SchemaDefinition(tables, fks, "Mock Schema");
        lenient().when(schemaService.getDatabaseSchema()).thenReturn(sampleSchema);
    }

    @Test
    void testHappyPath_ClearQuery_ValidPlan_ValidSql_ExecutesSuccessfully() {
        when(geminiService.generateResponse(anyString(), eq("classification"))).thenReturn("CLEAR_QUERY");
        when(geminiService.generateResponse(anyString(), eq("query planning"))).thenReturn("""
                TABLES:
                patients
                RELATIONSHIPS:
                """);
        when(geminiService.generateResponse(anyString(), eq("SQL generation"))).thenReturn("SELECT id, name FROM patients WHERE age > 30");
        when(sqlExecutionService.executeQuery(anyString())).thenReturn(List.of(Map.of("id", 1, "name", "Alice")));

        QueryRequest request = new QueryRequest();
        request.setQuery("Find all patients older than 30");

        QueryResponse response = queryService.process(request);

        assertTrue(response.isValid());
        assertNotNull(response.getData());
        assertEquals("Query executed successfully", response.getMessage());
        verify(sqlExecutionService, times(1)).executeQuery(anyString());
    }

    @Test
    void testDecisionAmbiguousQuery_HaltsPipeline() {
        when(geminiService.generateResponse(anyString(), eq("classification"))).thenReturn("AMBIGUOUS_QUERY");

        QueryRequest request = new QueryRequest();
        request.setQuery("List records");

        QueryResponse response = queryService.process(request);

        assertFalse(response.isValid());
        assertTrue(response.getMessage().contains("ambiguous"));
        verify(geminiService, never()).generateResponse(anyString(), eq("query planning"));
        verify(geminiService, never()).generateResponse(anyString(), eq("SQL generation"));
        verify(sqlExecutionService, never()).executeQuery(anyString());
    }

    @Test
    void testDecisionUnsupportedQuery_HaltsPipeline() {
        when(geminiService.generateResponse(anyString(), eq("classification"))).thenReturn("UNSUPPORTED_QUERY");

        QueryRequest request = new QueryRequest();
        request.setQuery("Show stock market price of bitcoin");

        QueryResponse response = queryService.process(request);

        assertFalse(response.isValid());
        assertTrue(response.getMessage().contains("cannot be answered"));
        verify(geminiService, never()).generateResponse(anyString(), eq("query planning"));
        verify(geminiService, never()).generateResponse(anyString(), eq("SQL generation"));
        verify(sqlExecutionService, never()).executeQuery(anyString());
    }

    @Test
    void testDecisionInvalidUnexpectedText_HaltsPipeline() {
        when(geminiService.generateResponse(anyString(), eq("classification"))).thenReturn("Sure! Let me check the database.");

        QueryRequest request = new QueryRequest();
        request.setQuery("Some question");

        QueryResponse response = queryService.process(request);

        assertFalse(response.isValid());
        assertTrue(response.getMessage().contains("unexpected classification output"));
        verify(geminiService, never()).generateResponse(anyString(), eq("query planning"));
        verify(geminiService, never()).generateResponse(anyString(), eq("SQL generation"));
        verify(sqlExecutionService, never()).executeQuery(anyString());
    }

    @Test
    void testPlannerReturnsAmbiguousQuery_HaltsPipeline() {
        when(geminiService.generateResponse(anyString(), eq("classification"))).thenReturn("CLEAR_QUERY");
        when(geminiService.generateResponse(anyString(), eq("query planning"))).thenReturn("AMBIGUOUS_QUERY");

        QueryRequest request = new QueryRequest();
        request.setQuery("Show appointments");

        QueryResponse response = queryService.process(request);

        assertFalse(response.isValid());
        assertTrue(response.getMessage().contains("ambiguous"));
        verify(geminiService, never()).generateResponse(anyString(), eq("SQL generation"));
        verify(sqlExecutionService, never()).executeQuery(anyString());
    }

    @Test
    void testPlannerReturnsUnsupportedQuery_HaltsPipeline() {
        when(geminiService.generateResponse(anyString(), eq("classification"))).thenReturn("CLEAR_QUERY");
        when(geminiService.generateResponse(anyString(), eq("query planning"))).thenReturn("UNSUPPORTED_QUERY");

        QueryRequest request = new QueryRequest();
        request.setQuery("Show hospital revenues");

        QueryResponse response = queryService.process(request);

        assertFalse(response.isValid());
        assertTrue(response.getMessage().contains("cannot be answered"));
        verify(geminiService, never()).generateResponse(anyString(), eq("SQL generation"));
        verify(sqlExecutionService, never()).executeQuery(anyString());
    }

    @Test
    void testPlannerReturnsMalformedPlan_HaltsPipeline() {
        when(geminiService.generateResponse(anyString(), eq("classification"))).thenReturn("CLEAR_QUERY");
        when(geminiService.generateResponse(anyString(), eq("query planning"))).thenReturn("I don't have tables to return");

        QueryRequest request = new QueryRequest();
        request.setQuery("Show data");

        QueryResponse response = queryService.process(request);

        assertFalse(response.isValid());
        assertTrue(response.getMessage().contains("malformed"));
        verify(geminiService, never()).generateResponse(anyString(), eq("SQL generation"));
        verify(sqlExecutionService, never()).executeQuery(anyString());
    }

    @Test
    void testInvalidQueryPlan_HaltsPipeline() {
        when(geminiService.generateResponse(anyString(), eq("classification"))).thenReturn("CLEAR_QUERY");
        when(geminiService.generateResponse(anyString(), eq("query planning"))).thenReturn("""
                TABLES:
                patients
                non_existent_table
                RELATIONSHIPS:
                """);

        QueryRequest request = new QueryRequest();
        request.setQuery("Show patients");

        QueryResponse response = queryService.process(request);

        assertFalse(response.isValid());
        assertTrue(response.getMessage().contains("invalid"));
        verify(geminiService, never()).generateResponse(anyString(), eq("SQL generation"));
        verify(sqlExecutionService, never()).executeQuery(anyString());
    }

    @Test
    void testInvalidSql_HaltsPipelineBeforeExecution() {
        when(geminiService.generateResponse(anyString(), eq("classification"))).thenReturn("CLEAR_QUERY");
        when(geminiService.generateResponse(anyString(), eq("query planning"))).thenReturn("""
                TABLES:
                patients
                RELATIONSHIPS:
                """);
        // SQL references doctor table not in approved plan
        when(geminiService.generateResponse(anyString(), eq("SQL generation"))).thenReturn("SELECT d.name FROM doctors d");

        QueryRequest request = new QueryRequest();
        request.setQuery("Show doctors");

        QueryResponse response = queryService.process(request);

        assertFalse(response.isValid());
        assertTrue(response.getMessage().contains("Generated SQL is not valid or safe"));
        verify(sqlExecutionService, never()).executeQuery(anyString());
    }

    @Test
    void testDmlSql_HaltsPipelineBeforeExecution() {
        when(geminiService.generateResponse(anyString(), eq("classification"))).thenReturn("CLEAR_QUERY");
        when(geminiService.generateResponse(anyString(), eq("query planning"))).thenReturn("""
                TABLES:
                patients
                RELATIONSHIPS:
                """);
        when(geminiService.generateResponse(anyString(), eq("SQL generation"))).thenReturn("DELETE FROM patients WHERE id = 1");

        QueryRequest request = new QueryRequest();
        request.setQuery("Delete patient 1");

        QueryResponse response = queryService.process(request);

        assertFalse(response.isValid());
        assertTrue(response.getMessage().contains("Generated SQL is not valid or safe"));
        verify(sqlExecutionService, never()).executeQuery(anyString());
    }
}