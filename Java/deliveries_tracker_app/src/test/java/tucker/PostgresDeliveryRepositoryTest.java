package tucker;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Component tests: PostgresDeliveryRepository + the database schema + Delivery/MaterialLine mapping.
 * Every test uses its own throwaway H2 database in PostgreSQL mode, so the live Supabase database is
 * never touched and the tests can be re-run any number of times.
 */
class PostgresDeliveryRepositoryTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 10, 15);

    private PostgresDeliveryRepository repo;

    @BeforeEach
    void openFreshDatabase() {
        repo = TestDatabase.inMemory();
    }

    @AfterEach
    void closeDatabase() {
        repo.close();
    }

    private static Delivery delivery(LocalDate date, String name, boolean delivered, boolean paid) {
        return new Delivery(0, date, LocalTime.of(9, 30), name, "88 Lakeview Ct", "612-555-0102", "Cash",
                List.of(new MaterialLine("Brown Mulch", "3 yd", "$35/yd")), "Gate code 4471", delivered, paid);
    }

    @Test
    void add_assignsAnId_andTheDeliveryCanBeReadBackUnchanged() {
        Delivery saved = delivery(TODAY, "Maria Alvarez", false, false);
        repo.add(saved);
        assertTrue(saved.id() > 0, "the database should assign an id");

        Delivery loaded = repo.findById(saved.id()).orElseThrow();
        assertEquals(TODAY, loaded.date());
        assertEquals(LocalTime.of(9, 30), loaded.time());
        assertEquals("Maria Alvarez", loaded.customerName());
        assertEquals("88 Lakeview Ct", loaded.address());
        assertEquals("612-555-0102", loaded.phone());
        assertEquals("Cash", loaded.paymentType());
        assertEquals("Gate code 4471", loaded.notes());
        assertEquals(List.of(new MaterialLine("Brown Mulch", "3 yd", "$35/yd")), loaded.items());
        assertFalse(loaded.isDelivered());
        assertFalse(loaded.isPaid());
    }

    @Test
    void add_withSeveralMaterials_keepsThemInTheSameOrder() {
        List<MaterialLine> items = List.of(
                new MaterialLine("Top Soil", "2 yd", "$32/yd"),
                new MaterialLine("Brown Mulch", "5 yd", ""),
                new MaterialLine("Sand", "1 ton", "$22/ton"));
        Delivery d = new Delivery(0, TODAY, LocalTime.NOON, "Tom Becker", "27 Birch Lane", "", "Check",
                items, "", false, false);
        repo.add(d);

        assertEquals(items, repo.findById(d.id()).orElseThrow().items());
    }

    @Test
    void update_savesChangedDetailsFlagsAndReplacesMaterials() {
        Delivery d = delivery(TODAY, "Maria Alvarez", false, false);
        repo.add(d);

        d.edit(TODAY.plusDays(3), LocalTime.of(14, 0), "Maria A. Alvarez", "9 Maple Ave", "612-555-7777",
                "Check", List.of(new MaterialLine("Compost", "4 yd", "$40/yd")), "Call first");
        d.deliveredProperty().set(true);
        repo.update(d);

        Delivery loaded = repo.findById(d.id()).orElseThrow();
        assertEquals(TODAY.plusDays(3), loaded.date());
        assertEquals("Maria A. Alvarez", loaded.customerName());
        assertEquals("Check", loaded.paymentType());
        assertEquals("Call first", loaded.notes());
        assertEquals(List.of(new MaterialLine("Compost", "4 yd", "$40/yd")), loaded.items());
        assertTrue(loaded.isDelivered());
        assertFalse(loaded.isPaid());
        assertEquals(1, repo.findAll().size(), "update must not create a second row");
    }

    @Test
    void activeAndArchivedQueries_splitDeliveriesCorrectly_includingTheDateBoundary() {
        Delivery archived = delivery(TODAY.minusDays(5), "Archived", true, true);
        Delivery overdue = delivery(TODAY.minusDays(3), "Overdue unpaid", true, false);
        Delivery today = delivery(TODAY, "Today", false, false);
        Delivery lastDay = delivery(TODAY.plusDays(6), "Last day in window", false, false);
        Delivery afterWindow = delivery(TODAY.plusDays(7), "After window", false, false);
        for (Delivery d : List.of(archived, overdue, today, lastDay, afterWindow)) repo.add(d);

        List<String> active = repo.findActiveThrough(TODAY.plusDays(6)).stream()
                .map(Delivery::customerName).toList();
        assertEquals(List.of("Overdue unpaid", "Today", "Last day in window"), active);

        List<String> archive = repo.findArchived().stream().map(Delivery::customerName).toList();
        assertEquals(List.of("Archived"), archive);

        // Marking the overdue one as paid archives it: it moves from the active list to the archive.
        overdue.paidProperty().set(true);
        repo.update(overdue);
        assertEquals(2, repo.findArchived().size());
        assertEquals(2, repo.findActiveThrough(TODAY.plusDays(6)).size());
    }

    @Test
    void savedDeliveries_surviveClosingAndReopeningTheDatabaseFile(@TempDir Path folder) {
        String url = "jdbc:h2:file:" + folder.resolve("deliveries-test") + ";MODE=PostgreSQL";

        long id;
        try (PostgresDeliveryRepository first = TestDatabase.open(url)) {
            Delivery d = delivery(TODAY, "Saved to disk", false, false);
            first.add(d);
            id = d.id();
        }

        try (PostgresDeliveryRepository second = TestDatabase.open(url)) {
            Optional<Delivery> loaded = second.findById(id);
            assertTrue(loaded.isPresent());
            assertEquals("Saved to disk", loaded.get().customerName());
            assertEquals(1, second.findAll().size());
        }
    }

    @Test
    void update_ofADeliveryThatWasNeverSaved_isRejected() {
        Delivery neverSaved = delivery(TODAY, "No id", false, false); // id is 0
        assertThrows(IllegalArgumentException.class, () -> repo.update(neverSaved));
    }

    @Test
    void update_ofARowThatDoesNotExist_throwsDatabaseException() {
        Delivery ghost = new Delivery(9999, TODAY, LocalTime.NOON, "Ghost", "Nowhere", "", "Cash",
                List.of(new MaterialLine("Sand", "1 yd", "")), "", false, false);
        assertThrows(DatabaseException.class, () -> repo.update(ghost));
        assertEquals(List.of(), repo.findAll());
    }

    @Test
    void failedInsert_isRolledBack_leavesNothingBehind_andKeepsTheIdUnassigned() {
        // A null customer name violates the table's NOT NULL rule, so the database refuses the row.
        Delivery bad = new Delivery(0, TODAY, LocalTime.NOON, null, "1 Main St", "", "Cash",
                List.of(new MaterialLine("Sand", "1 yd", "")), "", false, false);

        assertThrows(DatabaseException.class, () -> repo.add(bad));
        assertEquals(0, bad.id());
        assertEquals(List.of(), repo.findAll());
    }

    @Test
    void emptyDatabase_returnsEmptyResultsInsteadOfFailing() {
        assertEquals(List.of(), repo.findAll());
        assertEquals(List.of(), repo.findArchived());
        assertEquals(List.of(), repo.findActiveThrough(TODAY));
        assertEquals(Optional.empty(), repo.findById(1));
    }
}
