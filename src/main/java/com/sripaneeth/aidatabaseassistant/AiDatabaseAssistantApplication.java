package com.sripaneeth.aidatabaseassistant;

// import com.sripaneeth.aidatabaseassistant.service.SchemaService;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

@SpringBootApplication
public class AiDatabaseAssistantApplication {

    public static void main(String[] args) {
        SpringApplication.run(AiDatabaseAssistantApplication.class, args);
    }

//    @Bean
//    CommandLineRunner testSchema(SchemaService schemaService) {
//        return args -> {
//            System.out.println("\nDATABASE SCHEMA:");
//            System.out.println(schemaService.getDatabaseSchema());
//        };
//    }


}
