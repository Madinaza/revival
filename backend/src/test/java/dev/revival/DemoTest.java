package dev.revival;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.nio.file.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.*;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.junit.jupiter.*;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** The public demo: one container, guests at the front desk, invented rows, short memory. */
@Testcontainers
@SpringBootTest(properties = {"revival.demo.guest=true", "revival.demo.samples=true", "revival.retention-days=30", "revival.media-origin=https://media.example", "revival.admin.username=curator", "revival.admin.password=test-only-password"})
class DemoTest {
    @Container @ServiceConnection static final PostgreSQLContainer DB = new PostgreSQLContainer("postgres:18-alpine");
    @TempDir static Path site;

    @DynamicPropertySource
    static void site(DynamicPropertyRegistry r) throws Exception {
        Files.writeString(site.resolve("index.html"), "<title>Revival</title>");
        Files.writeString(site.resolve("admin.html"), "<title>Desk</title>");
        Files.writeString(Files.createDirectories(site.resolve("assets")).resolve("a.js"), "1");
        r.add("revival.site-dir", site::toString);
    }

    @Autowired WebApplicationContext context;
    @Autowired JdbcTemplate jdbc;
    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        jdbc.update("delete from test_drive_request where not sample");
    }

    MockHttpSession guest() throws Exception {
        return (MockHttpSession) mvc.perform(post("/api/guest").with(csrf())).andExpect(status().isNoContent()).andReturn().getRequest().getSession(false);
    }

    void real(String name, String age, String slot) {
        jdbc.update("insert into test_drive_request (reference, name, email, phone, message, staff_note, slot_at, status, created_at, updated_at) values (substr(md5(?), 1, 6), ?, 'grace.real@example.org', '555 1234', 'call my office', 'knows the owner', now() + ?::interval, 'COMPLETED', now() - ?::interval, now())", name, name, slot, age);
    }

    @Test
    void aGuestSeesTheDeskButNobodysDetails() throws Exception {
        real("Grace Real", "1 day", "1 day");
        var s = guest();
        mvc.perform(get("/api/session").session(s)).andExpect(jsonPath("$.guest").value(true)).andExpect(jsonPath("$.username").value("guest"));
        var list = mvc.perform(get("/api/admin/test-drives").session(s)).andExpect(status().isOk()).andExpect(jsonPath("$.items[0].name").value("G. R.")).andReturn().getResponse().getContentAsString();
        var week = mvc.perform(get("/api/admin/bookings?from=" + java.time.Instant.now().minusSeconds(86400)).session(s)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(list + week).doesNotContain("Grace", "Real", "example.org", "555", "office", "owner", "Sample");
        for (var url : new String[] {"/api/admin/summary", "/api/admin/report", "/api/admin/designs", "/api/admin/options", "/api/admin/calendar", "/api/admin/opening-times", "/api/admin/audit"})
            mvc.perform(get(url).session(s)).andExpect(status().isOk());
    }

    @Test
    void aGuestCannotSearchForAPerson() throws Exception {
        real("Grace Real", "1 day", "1 day");
        var s = guest();
        for (var q : new String[] {"grace", "real@example.org"}) mvc.perform(get("/api/admin/test-drives").param("q", q).session(s)).andExpect(jsonPath("$.total").value(0));
        mvc.perform(get("/api/admin/test-drives").param("q", "grace").with(user("curator").roles("ADMIN"))).andExpect(jsonPath("$.total").value(1)).andExpect(jsonPath("$.items[0].email").value("grace.real@example.org"));
    }

    @Test
    void aGuestChangesNothing() throws Exception {
        var s = guest();
        var json = MediaType.APPLICATION_JSON;
        mvc.perform(get("/api/admin/test-drives.csv").session(s)).andExpect(status().isForbidden());
        for (var r : new org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder[] {patch("/api/admin/test-drives/1"), put("/api/admin/options/1"), post("/api/admin/options"), put("/api/admin/calendar"), put("/api/admin/opening-times")})
            mvc.perform(r.session(s).with(csrf()).contentType(json).content("{}")).andExpect(status().isForbidden());
    }

    @Test
    void theAdminAccountsNameIsNotShownToGuests() throws Exception {
        jdbc.update("insert into audit_entry (at, actor, action, subject, detail) values (now(), 'curator', 'x', 'y', 'z')");
        mvc.perform(get("/api/admin/audit").session(guest())).andExpect(jsonPath("$.items[0].actor").value("staff"));
        mvc.perform(get("/api/admin/audit").with(user("curator").roles("ADMIN"))).andExpect(jsonPath("$.items[0].actor").value("curator"));
    }

    @Test
    void samplesAreReplacedOnEveryStartAndRealRowsStay() throws Exception {
        real("Grace Real", "1 day", "1 day");
        var samples = "select count(*) from test_drive_request where sample";
        var before = jdbc.queryForObject(samples, Integer.class);
        assertThat(before).isEqualTo(8);
        context.getBean("samples", ApplicationRunner.class).run(null);
        assertThat(jdbc.queryForObject(samples, Integer.class)).isEqualTo(before);
        assertThat(jdbc.queryForObject("select count(*) from design where sample", Integer.class)).isEqualTo(10);
        assertThat(jdbc.queryForObject("select count(*) from test_drive_request where not sample", Integer.class)).isOne();
    }

    @Test
    void oldRequestsAreForgottenOnceTheirDayHasPassed() {
        real("Old Past", "31 days", "-1 day");
        real("Old Future", "31 days", "5 days");
        real("New Past", "2 days", "-1 day");
        ReflectionTestUtils.invokeMethod(context.getBean("retention"), "sweep");
        assertThat(jdbc.queryForList("select name from test_drive_request where not sample order by name", String.class)).containsExactly("New Past", "Old Future");
    }

    @Test
    void theSameServerDeliversTheSite() throws Exception {
        mvc.perform(get("/")).andExpect(status().isOk()).andExpect(forwardedUrl("/index.html"));
        mvc.perform(get("/index.html")).andExpect(status().isOk()).andExpect(content().string(containsString("Revival"))).andExpect(header().string("Cache-Control", containsString("max-age=600")))
            .andExpect(header().string("Content-Security-Policy", containsString("connect-src 'self' data: blob: https://media.example;")));
        mvc.perform(get("/assets/a.js")).andExpect(header().string("Cache-Control", containsString("immutable")));
        mvc.perform(get("/admin")).andExpect(redirectedUrl("/admin.html"));
        mvc.perform(get("/nothing.html")).andExpect(status().isNotFound());
        mvc.perform(get("/../application.yml")).andExpect(status().is4xxClientError());
        mvc.perform(get("/api/nothing")).andExpect(status().isUnauthorized());
    }
}
