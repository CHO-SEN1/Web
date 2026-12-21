package org.campusflow;

import static org.campusflow.Inputs.*;

import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/platform/chat")
class PlatformChat {
    private final Platform platform;
    private final Db db;
    private final ChatMessages messages;

    PlatformChat(Platform platform, Db db, ChatMessages messages) {
        this.platform = platform;
        this.db = db;
        this.messages = messages;
    }

    @GetMapping
    Map<String,Object> inbox(HttpServletRequest request) {
        platform.require(request);
        var contacts = new ArrayList<Map<String,Object>>();
        for (var choice : Schools.choices()) {
            var school = Schools.find(choice.get("id"));
            if (school == null) continue;
            var summary = Schools.within(school,() -> {
                var admin = SchoolChat.schoolAdministrator(db);
                if (admin == null) return null;
                var contact = Map.<String,Object>of("id",school.id(),"name",school.name(),"role","admin",
                    "school",school.name(),"group","conversations");
                return messages.summary(contact,ChatMessages.PLATFORM,string(admin,"id"));
            });
            if (summary != null) contacts.add(summary);
        }
        contacts.sort((a,b) -> string(b,"updated").compareTo(string(a,"updated")));
        return Map.of("contacts",contacts,"requests",List.of());
    }

    @GetMapping("/messages/{school}")
    Map<String,Object> page(HttpServletRequest request,@PathVariable String school,
            @RequestParam(defaultValue="0") long before,@RequestParam(defaultValue="0") long after) {
        return withAdmin(request,school,peer -> messages.page(ChatMessages.PLATFORM,peer,before,after));
    }

    @PostMapping("/messages/{school}")
    Map<String,Object> send(HttpServletRequest request,@PathVariable String school,
            @RequestBody Map<String,Object> input) {
        return withAdmin(request,school,peer -> {
            messages.send(ChatMessages.PLATFORM,peer,ChatMessages.nonce(input),ChatMessages.body(input));
            return Map.of("ok",true);
        });
    }

    @PostMapping("/messages/{school}/read")
    Map<String,Object> read(HttpServletRequest request,@PathVariable String school,
            @RequestBody Map<String,Object> input) {
        return withAdmin(request,school,peer -> messages.read(ChatMessages.PLATFORM,peer,SchoolChat.readPosition(input)));
    }

    private <T> T withAdmin(HttpServletRequest request, String schoolId, Function<String,T> work) {
        platform.require(request);
        var school = Schools.find(schoolId);
        if (school == null) throw missing();
        return Schools.within(school,() -> work.apply(string(exists(SchoolChat.schoolAdministrator(db)),"id")));
    }
}
