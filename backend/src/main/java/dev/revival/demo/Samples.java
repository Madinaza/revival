package dev.revival.demo;

import dev.revival.booking.Calendar;
import dev.revival.common.Codes;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Fills a public demo with invented designs and requests, dated around today. Replaces its own rows on every start and touches no others. */
@Component
@ConditionalOnBooleanProperty("revival.demo.samples")
class Samples implements ApplicationRunner {
    private record Person(String name, String status, String message, String note) {}

    private static final List<Person> PEOPLE = List.of(
        new Person("Ines Sample", "NEW", "Is the hood scoop functional?", null),
        new Person("Tomasz Sample", "NEW", null, null),
        new Person("Aylin Sample", "CONFIRMED", "I would like to hear it idle.", "Warm the engine up at 13:30."),
        new Person("Marek Sample", "CONFIRMED", null, "Prefers the back road."),
        new Person("Leyla Sample", "COMPLETED", null, "Loved the seats, found the clutch heavy."),
        new Person("Jonas Sample", "COMPLETED", "Two of us, if that is possible.", null),
        new Person("Zofia Sample", "CANCELLED", null, "Moved abroad."),
        new Person("Elena Sample", "COMPLETED", null, null));
    private static final String[][] CARS = {
        {"oxblood", "gloss", "gunmetal"}, {"ivory", "satin", "brass"}, {"obsidian", "gloss", "polished-steel"}, {"oxblood", "satin", "brass"},
        {"bare-steel", "satin", "gunmetal"}, {"obsidian", "satin", "gunmetal"}, {"aged-brass", "gloss", "gunmetal"}, {"oxblood", "gloss", "brass"},
        {"ivory", "gloss", "gunmetal"}, {"obsidian", "gloss", "brass"}};
    /** How many days ago each design was saved. */
    private static final int[] SAVED = {1, 2, 4, 9, 11, 16, 24, 31, 45, 60};

    private final JdbcClient jdbc;
    private final Calendar calendar;
    private final Clock clock;

    Samples(JdbcClient jdbc, Calendar calendar, Clock clock) {
        this.jdbc = jdbc;
        this.calendar = calendar;
        this.clock = clock;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        jdbc.sql("delete from test_drive_request where sample").update();
        jdbc.sql("delete from design d where sample and not exists (select 1 from test_drive_request t where t.design_id = d.id)").update();
        var designs = new ArrayList<Long>();
        for (int i = 0; i < CARS.length; i++) designs.add(design(CARS[i], clock.instant().minus(Duration.ofDays(SAVED[i])).minusSeconds(i * 4000L)));
        var free = calendar.days(calendar.today().plusDays(1), 14).stream().flatMap(d -> d.slots().stream()).filter(Calendar.Slot::free).map(Calendar.Slot::startsAt).iterator();
        for (int i = 0; i < PEOPLE.size(); i++) {
            var p = PEOPLE.get(i);
            boolean live = p.status.equals("NEW") || p.status.equals("CONFIRMED");
            if (live && !free.hasNext()) continue;
            var slot = live ? free.next() : clock.instant().minus(Duration.ofDays(3L + i)).truncatedTo(java.time.temporal.ChronoUnit.HOURS);
            if (live && free.hasNext()) free.next(); // leave some gaps in the calendar
            var made = Timestamp.from(clock.instant().minus(Duration.ofDays(SAVED[i])));
            jdbc.sql("""
                insert into test_drive_request (reference, name, email, slot_at, message, design_id, status, staff_note, created_at, updated_at, sample)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, true)""")
                .params(Arrays.asList(Codes.unique(6, this::taken), p.name, p.name.split(" ")[0].toLowerCase(Locale.ROOT) + "@example.com", Timestamp.from(slot), p.message, designs.get(i), p.status, p.note, made, made)).update();
        }
    }

    private boolean taken(String code) {
        return jdbc.sql("select exists (select 1 from test_drive_request where reference = :c) or exists (select 1 from design where code = :c)").param("c", code).query(Boolean.class).single();
    }

    private long design(String[] car, Instant at) {
        return jdbc.sql("""
            insert into design (code, paint_id, finish_id, wheels_id, headlights, taillights, base_cents, paint_cents, finish_cents, wheels_cents, total_cents, created_at, sample)
            select :code, p.id, f.id, w.id, true, true, b.price_cents, p.price_cents, f.price_cents, w.price_cents, b.price_cents + p.price_cents + f.price_cents + w.price_cents, :at, true
            from option_item b, option_item p, option_item f, option_item w
            where b.kind = 'BASE' and p.kind = 'PAINT' and p.code = :paint and f.kind = 'FINISH' and f.code = :finish and w.kind = 'WHEELS' and w.code = :wheels
            returning id""")
            .param("code", Codes.unique(8, this::taken)).param("at", Timestamp.from(at)).param("paint", car[0]).param("finish", car[1]).param("wheels", car[2]).query(Long.class).single();
    }
}
