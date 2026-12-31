package com.sripaneeth.aidatabaseassistant.dto;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class QueryDecisionTest {

    @Test
    void testExactTokens() {
        assertEquals(QueryDecision.CLEAR_QUERY, QueryDecision.parse("CLEAR_QUERY"));
        assertEquals(QueryDecision.AMBIGUOUS_QUERY, QueryDecision.parse("AMBIGUOUS_QUERY"));
        assertEquals(QueryDecision.UNSUPPORTED_QUERY, QueryDecision.parse("UNSUPPORTED_QUERY"));
    }

    @Test
    void testCaseInsensitivityAndWhitespace() {
        assertEquals(QueryDecision.CLEAR_QUERY, QueryDecision.parse("  clear_query  "));
        assertEquals(QueryDecision.AMBIGUOUS_QUERY, QueryDecision.parse("\nAmbiguous_Query\t"));
        assertEquals(QueryDecision.UNSUPPORTED_QUERY, QueryDecision.parse(" unsupported_query "));
    }

    @Test
    void testMarkdownCodeFences() {
        assertEquals(QueryDecision.CLEAR_QUERY, QueryDecision.parse("```text\nCLEAR_QUERY\n```"));
        assertEquals(QueryDecision.AMBIGUOUS_QUERY, QueryDecision.parse("```\nAMBIGUOUS_QUERY\n```"));
        assertEquals(QueryDecision.UNSUPPORTED_QUERY, QueryDecision.parse("```\nUNSUPPORTED_QUERY\n```"));
    }

    @Test
    void testRejectMultipleDecisionTokens() {
        assertEquals(QueryDecision.INVALID, QueryDecision.parse("CLEAR_QUERY but could be AMBIGUOUS_QUERY"));
        assertEquals(QueryDecision.INVALID, QueryDecision.parse("UNSUPPORTED_QUERY and CLEAR_QUERY"));
        assertEquals(QueryDecision.INVALID, QueryDecision.parse("CLEAR_QUERY AMBIGUOUS_QUERY UNSUPPORTED_QUERY"));
    }

    @Test
    void testRejectUnexpectedConversationalOutput() {
        assertEquals(QueryDecision.INVALID, QueryDecision.parse("Sure, I can help you with this CLEAR_QUERY request"));
        assertEquals(QueryDecision.INVALID, QueryDecision.parse("I am unable to answer this question."));
        assertEquals(QueryDecision.INVALID, QueryDecision.parse("SELECT * FROM patients"));
    }

    @Test
    void testRejectNullOrBlank() {
        assertEquals(QueryDecision.INVALID, QueryDecision.parse(null));
        assertEquals(QueryDecision.INVALID, QueryDecision.parse(""));
        assertEquals(QueryDecision.INVALID, QueryDecision.parse("    "));
    }
}