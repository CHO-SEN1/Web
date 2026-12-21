package org.campusflow;

import java.nio.file.Files;
import java.nio.file.Path;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

@SpringBootApplication
public class CampusFlow {
    public static void main(String[] args) {
        SpringApplication.run(CampusFlow.class, args);
    }

    @Bean
    ApplicationRunner initialize(SchoolDirectory directory, Platform platform, SchoolSeed seed, SchoolTeachingSeed teaching,
            Usernames usernames, SeedLogins logins, Community community,
            @Value("${campusflow.storage}") String storage) {
        return args -> {
            Files.createDirectories(Path.of(storage).toAbsolutePath());
            directory.initialize();
            platform.bootstrap();
            for (var record : directory.list()) {
                var school = SchoolDirectory.entry(record).school();
                Schools.within(school, () -> {
                    directory.schema("schema.sql");
                    if (Schools.ALL.contains(school)) {
                        seed.install(school);
                        usernames.backfill();
                        logins.migrate(school);
                        teaching.install(school);
                    }
                    community.install();
                    return null;
                });
            }
            org.slf4j.LoggerFactory.getLogger(CampusFlow.class).info("Initialized {} schools",directory.list().size());
        };
    }
}
