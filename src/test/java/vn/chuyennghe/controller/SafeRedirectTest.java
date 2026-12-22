package vn.chuyennghe.controller;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SafeRedirectTest {

    @Test
    void acceptsLocalPaths() {
        assertEquals("/jobs/3", CandidateController.safeLocalPath("/jobs/3", "/jobs"));
        assertEquals("/jobs?q=java", CandidateController.safeLocalPath("/jobs?q=java", "/jobs"));
    }

    @Test
    void blocksOpenRedirects() {
        assertEquals("/jobs", CandidateController.safeLocalPath("//evil.com", "/jobs"));
        assertEquals("/jobs", CandidateController.safeLocalPath("/\\evil.com", "/jobs"));
        assertEquals("/jobs", CandidateController.safeLocalPath("https://evil.com", "/jobs"));
        assertEquals("/jobs", CandidateController.safeLocalPath("/a://evil", "/jobs"));
        assertEquals("/jobs", CandidateController.safeLocalPath(null, "/jobs"));
        assertEquals("/jobs", CandidateController.safeLocalPath("/ok\r\nSet-Cookie: x", "/jobs"));
    }
}
