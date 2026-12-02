package tucker;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Component tests: DeliveryService working together with DeliveryValidator and a repository.
 * Most tests use a real repository on a throwaway in-memory database (H2 in PostgreSQL mode); two use a fake repository that always fails.
 */
class DeliveryServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 10, 15);

    private PostgresDeliveryRepository repo;
    private DeliveryService service;

    @BeforeEach
    void setUp() {
        repo = TestDatabase.inMemory();
        service = new DeliveryService(repo);
    }

    @AfterEach
    void tearDown() {
        repo.close();
    }

    private static DeliveryForm form(String name, String address, List<MaterialLine> materials) {
        return new DeliveryForm(name, address, " 612-555-0101 ", TODAY, LocalTime.of(8, 0), "Check",
                materials, "  Gate code 12  ");
    }

    private static final List<MaterialLine> MULCH = List.of(new MaterialLine("Black Mulch", "20 yd", "$34/yd"));

    /** A repository whose writes always fail, to simulate a database outage. */
    private static class FailingRepository implements DeliveryRepository {
        @Override public List<Delivery> findActiveThrough(LocalDate lastDate) { return List.of(); }
        @Override public List<Delivery> findArchived() { return List.of(); }
        @Override public List<Delivery> findAll() { return List.of(); }
        @Override public Optional<Delivery> findById(long id) { return Optional.empty(); }
        @Override public List<Delivery> searchByCustomerName(String text) { return List.of(); }
        @Override public void add(Delivery delivery) { throw new DatabaseException("database is offline"); }
        @Override public void update(Delivery delivery) { throw new DatabaseException("database is offline"); }
    }

    @Test
    void create_withValidForm_savesATrimmedDeliveryThatCanBeRetrieved() {
        SaveResult result = service.create(form("  Hillcrest HOA  ", " 300 Hillcrest Dr ", MULCH));

        assertTrue(result.success());
        assertEquals(List.of(), result.errors());
        Delivery saved = repo.findById(result.delivery().id()).orElseThrow();
        assertEquals("Hillcrest HOA", saved.customerName());
        assertEquals("300 Hillcrest Dr", saved.address());
        assertEquals("612-555-0101", saved.phone());
        assertEquals("Gate code 12", saved.notes());
        assertEquals("Check", saved.paymentType());
        assertEquals(MULCH, saved.items());
        assertFalse(saved.isDelivered());
        assertFalse(saved.isPaid());
    }

    @Test
    void create_withInvalidForm_reportsEveryProblem_andSavesNothing() {
        SaveResult result = service.create(form("", "", List.of()));

        assertFalse(result.success());
        assertNull(result.delivery());
        assertEquals(List.of("Name is required.", "Address is required.", "Select at least one material."),
                result.errors());
        assertEquals(List.of(), repo.findAll());
    }

    @Test
    void edit_withValidForm_updatesTheSavedRecord_andKeepsDeliveredPaidFlags() {
        Delivery d = service.create(form("Hillcrest HOA", "300 Hillcrest Dr", MULCH)).delivery();
        d.deliveredProperty().set(true);
        repo.update(d);

        List<MaterialLine> newItems = List.of(new MaterialLine("Compost", "4 yd", "$40/yd"));
        SaveResult result = service.edit(d, form("Hillcrest Homeowners", "301 Hillcrest Dr", newItems));

        assertTrue(result.success());
        Delivery reloaded = repo.findById(d.id()).orElseThrow();
        assertEquals("Hillcrest Homeowners", reloaded.customerName());
        assertEquals("301 Hillcrest Dr", reloaded.address());
        assertEquals(newItems, reloaded.items());
        assertTrue(reloaded.isDelivered(), "editing must not reset the delivered checkbox");
        assertEquals(1, repo.findAll().size());
    }

    @Test
    void edit_withInvalidForm_leavesBothTheSavedAndInMemoryDeliveryUnchanged() {
        Delivery d = service.create(form("Hillcrest HOA", "300 Hillcrest Dr", MULCH)).delivery();

        SaveResult result = service.edit(d, form("Hillcrest HOA", "", MULCH)); // blank address

        assertFalse(result.success());
        assertEquals(List.of("Address is required."), result.errors());
        assertEquals("300 Hillcrest Dr", d.address());
        assertEquals("300 Hillcrest Dr", repo.findById(d.id()).orElseThrow().address());
    }

    @Test
    void edit_withNoDeliverySelected_failsWithAMessage() {
        SaveResult result = service.edit(null, form("A", "B", MULCH));
        assertFalse(result.success());
        assertEquals(List.of("No delivery was selected to edit."), result.errors());
    }

    @Test
    void create_whenTheDatabaseFails_reportsTheErrorInsteadOfThrowing() {
        DeliveryService offline = new DeliveryService(new FailingRepository());

        SaveResult result = offline.create(form("Hillcrest HOA", "300 Hillcrest Dr", MULCH));

        assertFalse(result.success());
        assertEquals(1, result.errors().size());
        assertTrue(result.errors().get(0).contains("database is offline"));
    }

    @Test
    void edit_whenTheDatabaseFails_putsTheDeliveryBackTheWayItWas() {
        Delivery d = new Delivery(5, TODAY, LocalTime.NOON, "Original Name", "1 Original St", "", "Cash",
                MULCH, "original notes", false, false);
        DeliveryService offline = new DeliveryService(new FailingRepository());

        SaveResult result = offline.edit(d, form("Changed Name", "2 Changed St", MULCH));

        assertFalse(result.success());
        assertEquals("Original Name", d.customerName());
        assertEquals("1 Original St", d.address());
        assertEquals("original notes", d.notes());
        assertEquals("Cash", d.paymentType());
    }
}
