package com.sripaneeth.aidatabaseassistant.integration;

import com.sripaneeth.aidatabaseassistant.dto.QueryRequest;
import com.sripaneeth.aidatabaseassistant.dto.QueryResponse;
import com.sripaneeth.aidatabaseassistant.service.QueryService;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
@Tag("integration")
public abstract class BaseRealLlmIntegrationTest {

    @Autowired
    protected QueryService queryService;

    @Autowired
    protected IntegrationTestDataSetup testDataSetup;

    @BeforeEach
    void setUpIntegrationTest() {
        checkApiKeyConfigured();
        testDataSetup.cleanAndSeedDatabase();
    }

    protected void checkApiKeyConfigured() {
        String apiKey = System.getenv("GOOGLE_API_KEY");
        if (apiKey == null || apiKey.isBlank()) {
            apiKey = System.getProperty("google.api.key");
        }
        Assumptions.assumeTrue(
                apiKey != null && !apiKey.isBlank(),
                "GOOGLE_API_KEY is not configured in the environment or system properties. Skipping real LLM integration test."
        );
    }

    protected QueryResponse executeRealPipeline(String testName, String naturalLanguageQuery) {
        IntegrationTestObservability.logTestHeader(testName, naturalLanguageQuery);

        QueryRequest request = new QueryRequest();
        request.setQuery(naturalLanguageQuery);

        QueryResponse response = queryService.process(request);

        IntegrationTestObservability.logPipelineResult(response);

        if (!response.isValid()) {
            IntegrationTestObservability.logFailure(testName, "Pipeline Processing", response.getMessage());
        }

        return response;
    }
}