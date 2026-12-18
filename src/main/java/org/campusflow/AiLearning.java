package org.campusflow;

import static org.campusflow.Inputs.string;

import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/ai/sections")
class AiLearning {
    private final Access access;

    AiLearning(Access access) {
        this.access = access;
    }

    @GetMapping
    List<SectionSummary> sections(HttpServletRequest request) {
        return access.sections(access.role(request, "student"))
            .stream().map(SectionSummary::from).toList();
    }

    @GetMapping("/{id}")
    SectionSummary section(HttpServletRequest request, @PathVariable String id) {
        var student = access.role(request, "student");
        return SectionSummary.from(access.section(student, id, false));
    }

    record SectionSummary(String id, String title, String code, String term) {
        static SectionSummary from(Map<String, Object> row) {
            return new SectionSummary(string(row, "id"), string(row, "title"),
                string(row, "code"), string(row, "term"));
        }
    }
}
