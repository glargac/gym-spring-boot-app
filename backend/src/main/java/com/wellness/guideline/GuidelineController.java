package com.wellness.guideline;

import java.util.List;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Admin-only through the /api/admin/** rule in SecurityConfig. Only present with the "postgres" profile. */
@RestController
@RequestMapping("/api/admin/guidelines")
@Profile("postgres")
public class GuidelineController {

    private final GuidelineService service;

    public GuidelineController(GuidelineService service) {
        this.service = service;
    }

    /** Synchronous (201 when stored): an occasional admin action, unlike the users' health document uploads. */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public GuidelineSummary add(@RequestParam("title") String title,
                                @RequestParam(name = "dietType", required = false) String dietType,
                                @RequestParam("file") MultipartFile file) {
        return service.ingest(title, dietType, file);
    }

    @GetMapping
    public List<GuidelineSummary> list() {
        return service.list();
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable long id) {
        service.delete(id);
    }
}
