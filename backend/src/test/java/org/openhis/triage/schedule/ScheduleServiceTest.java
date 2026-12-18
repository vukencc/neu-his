// Codex 辅助生成。使用独立的 H2 数据库和真实事务测试余号、失效、重试与并发。
package org.openhis.triage.schedule;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openhis.triage.TriageProblem;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.function.IntFunction;

import static org.assertj.core.api.Assertions.*;

@ActiveProfiles("test")
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:triage_schedule_test;MODE=MySQL;LOCK_TIMEOUT=10000")
class ScheduleServiceTest {
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    @Autowired ScheduleService service;
    @Autowired JdbcTemplate db;
    private LocalDate today;

    @BeforeEach
    void resetDemoData() {
        today = LocalDate.now(ZONE);
        db.update("DELETE FROM triage_booking");
        db.update("DELETE FROM triage_slot");
        db.update("DELETE FROM triage_doctor");
        db.update("DELETE FROM department");
        var seed = new ResourceDatabasePopulator(new ClassPathResource("db/data.sql"));
        seed.setSqlScriptEncoding("UTF-8");
        seed.execute(db.getDataSource());
    }

    @Test
    void rollsForwardAllSixDepartmentsWithoutReplacingExistingSlots() {
        db.update("DELETE FROM triage_slot WHERE slot_date = ?", today.plusDays(2));
        for (long department = 1; department <= 6; department++) {
            var start = LocalDateTime.now(ZONE);
            var slots = service.available(department);
            assertThat(slots).hasSizeBetween(6, 9);
            assertThat(service.available(department)).isEqualTo(slots);
            assertThat(slots).extracting(Slot::date).contains(today.plusDays(1), today.plusDays(2));
            assertThat(slots.stream().map(Slot::doctorName).distinct()).hasSize(3);
            for (var slot : slots) {
                assertThat(slot.departmentId()).isEqualTo(department);
                assertThat(slot.date()).isBetween(today, today.plusDays(2));
                assertThat(slot.period()).matches("(上午|下午) [0-9]{2}:[0-9]{2}–[0-9]{2}:[0-9]{2}");
                assertThat(slot.date().atTime(LocalTime.parse(slot.period().substring(3, 8)))).isAfter(start);
                assertThat(slot.remaining()).isPositive();
                assertThat(slot.fee()).isPositive();
                assertThat(slot.title()).isNotBlank();
                assertThat(slot.specialty()).isNotBlank();
            }
        }
        assertThat(service.available(99)).isEmpty();
        assertThat(service.available(100)).isEmpty();
    }

    @Test
    void rejectsWrongDepartmentIneligibleOrChangedSlotsAtConfirmation() {
        var day = tomorrow(1);
        var off = day.get(0);
        var full = day.get(1);
        var absent = day.get(2);
        unavailable(2, off.id());
        unavailable(99, off.id());
        unavailable(1, -1);
        db.update("UPDATE triage_slot SET enabled = 0 WHERE id = ?", off.id());
        db.update("UPDATE triage_slot SET remaining = 0 WHERE id = ?", full.id());
        db.update("UPDATE triage_doctor SET enabled = 0 WHERE id = 13");
        assertThat(tomorrow(1)).isEmpty();
        for (var s : day) unavailable(1, s.id());
        assertThat(remaining(off)).isEqualTo(off.remaining());
        assertThat(remaining(absent)).isEqualTo(absent.remaining());
        assertThat(remaining(full)).isZero();
        assertThat(bookings()).isZero();
    }

    @Test
    void blocksPastStartedAndDistantShiftsEvenWhenReferencedDirectly() {
        var day = tomorrow(1);
        db.update("UPDATE triage_slot SET slot_date = ? WHERE id = ?", today.minusDays(7), day.get(0).id());
        db.update("UPDATE triage_slot SET slot_date = ? WHERE id = ?", today.plusDays(7), day.get(1).id());
        db.update("UPDATE triage_doctor SET start_time = '00:00:00' WHERE id = 11");
        long started = db.queryForObject("SELECT id FROM triage_slot WHERE doctor_id = 11 AND slot_date = ?",
                Long.class, today);
        assertThat(service.available(1)).extracting(Slot::id).doesNotContain(day.get(0).id(), day.get(1).id(), started);
        unavailable(1, day.get(0).id());
        unavailable(1, day.get(1).id());
        unavailable(1, started);
        assertThat(bookings()).isZero();
    }

    @Test
    void returnsOriginalSnapshotAfterSaleAndRejectsForgedConfirmation() {
        var slot = tomorrow(1).get(0);
        var owner = uuid();
        var confirmation = uuid();
        assertThatThrownBy(() -> service.book(owner, "invalid", 1, slot.id())).isInstanceOf(TriageProblem.class);
        assertThatThrownBy(() -> service.book(null, confirmation, 1, slot.id())).isInstanceOf(TriageProblem.class);
        db.update("UPDATE triage_slot SET remaining = 1 WHERE id = ?", slot.id());
        var receipt = service.book(owner, confirmation, 1, slot.id());
        assertThat(receipt.number()).startsWith("GH-");
        assertThat(receipt).isEqualTo(new Receipt(receipt.number(), slot.id(), slot.doctorName(),
                "内科", slot.date(), slot.period(), slot.fee()));
        assertThat(service.available(1)).extracting(Slot::id).doesNotContain(slot.id());
        db.update("UPDATE triage_doctor SET doctor_name = '模拟更名', fee = 99.00 WHERE id = 11");
        db.update("UPDATE department SET delmark = 0 WHERE id = 1");
        assertThat(service.book(owner, confirmation, 1, slot.id())).isEqualTo(receipt);
        assertThat(service.available(1)).isEmpty();
        assertThat(remaining(slot)).isZero();
        assertThat(bookings()).isOne();
    }

    @Test
    void rollsBackReservedQuotaIfOwnerOrConfirmationWasUsedElsewhere() {
        var first = tomorrow(1).get(0);
        var other = tomorrow(2).get(0);
        String owner = uuid(), confirmation = uuid();
        service.book(owner, confirmation, 1, first.id());
        assertThatThrownBy(() -> service.book(uuid(), confirmation, 2, other.id()))
                .isInstanceOf(TriageProblem.class).hasMessageContaining("确认");
        assertThatThrownBy(() -> service.book(owner, uuid(), 2, other.id()))
                .isInstanceOf(TriageProblem.class).hasMessageContaining("确认");
        assertThatThrownBy(() -> service.book(owner, confirmation, 2, other.id()))
                .isInstanceOf(TriageProblem.class).hasMessageContaining("确认");
        assertThat(remaining(first)).isEqualTo(first.remaining() - 1);
        assertThat(remaining(other)).isEqualTo(other.remaining());
        assertThat(tomorrow(2)).contains(other);
        assertThat(bookings()).isOne();
    }

    @Test
    void rejectsDoctorDetailsOrFeeChangedAfterPreviewWithoutTakingQuota() {
        var slot = tomorrow(1).get(0);
        assertThatThrownBy(() -> service.book(uuid(), uuid(), 2, slot)).isInstanceOf(TriageProblem.class);
        for (String change : List.of("doctor_name = '模拟改名'", "job_title = '新职称'",
                "specialty = '新方向'", "start_time = '08:45:00'", "end_time = '09:45:00'", "fee = 20.00")) {
            var expected = tomorrow(1).get(0);
            db.update("UPDATE triage_doctor SET " + change + " WHERE id = 11");
            assertThatThrownBy(() -> service.book(uuid(), uuid(), 1, expected))
                    .isInstanceOf(TriageProblem.class).hasMessageContaining("号源");
        }
        assertThat(remaining(slot)).isEqualTo(slot.remaining());
        assertThat(bookings()).isZero();
    }

    @Test
    void rejectsDateMovedToAnotherBookableDay() {
        var expected = tomorrow(1).get(0);
        db.update("DELETE FROM triage_slot WHERE doctor_id = 11 AND slot_date = ?", today.plusDays(2));
        db.update("UPDATE triage_slot SET slot_date = ? WHERE id = ?", today.plusDays(2), expected.id());
        assertThatThrownBy(() -> service.book(uuid(), uuid(), 1, expected))
                .isInstanceOf(TriageProblem.class).hasMessageContaining("号源");
        assertThat(remaining(expected)).isEqualTo(expected.remaining());
        assertThat(bookings()).isZero();
    }

    @Test
    void allowsChangedPositiveQuotaAndReplaysReceiptDespiteLaterFeeChange() {
        var expected = tomorrow(1).get(0);
        var owner = uuid();
        var confirmation = uuid();
        db.update("UPDATE triage_slot SET remaining = 2 WHERE id = ?", expected.id());
        var receipt = service.book(owner, confirmation, 1, expected);
        db.update("UPDATE triage_doctor SET fee = 99.00 WHERE id = 11");
        assertThat(service.book(owner, confirmation, 1, expected)).isEqualTo(receipt);
        assertThat(remaining(expected)).isOne();
        assertThat(bookings()).isOne();
    }

    @Test
    void eightPeopleCompeteForLastNumber() throws Exception {
        var slot = tomorrow(1).get(0);
        db.update("UPDATE triage_slot SET remaining = 1 WHERE id = ?", slot.id());
        var receipts = race(i -> service.book(uuid(), uuid(), 1, slot.id()));
        assertThat(receipts).hasSize(1);
        assertThat(remaining(slot)).isZero();
        assertThat(bookings()).isOne();
    }

    @Test
    void concurrentRetriesOfLastNumberReceiveIdenticalReceipts() throws Exception {
        var slot = tomorrow(2).get(0);
        db.update("UPDATE triage_slot SET remaining = 1 WHERE id = ?", slot.id());
        String owner = uuid(), confirmation = uuid();
        var receipts = race(i -> service.book(owner, confirmation, 2, slot.id()));
        assertThat(receipts).hasSize(8).containsOnly(receipts.get(0));
        assertThat(remaining(slot)).isZero();
        assertThat(bookings()).isOne();
    }

    @Test
    void concurrentRequestsFromOneSessionAcrossDepartmentsOnlyBookOnce() throws Exception {
        var a = tomorrow(1).get(0);
        var b = tomorrow(2).get(0);
        String owner = uuid();
        var receipts = race(i -> i % 2 == 0 ? service.book(owner, uuid(), 1, a.id())
                : service.book(owner, uuid(), 2, b.id()));
        assertThat(receipts).hasSize(1);
        assertThat(remaining(a) + remaining(b)).isEqualTo(a.remaining() + b.remaining() - 1);
        assertThat(bookings()).isOne();
    }

    private static List<Receipt> race(IntFunction<Receipt> task) throws Exception {
        var executor = Executors.newFixedThreadPool(8);
        var start = new CyclicBarrier(8);
        var futures = new ArrayList<Future<Receipt>>();
        try {
            for (int index = 0; index < 8; index++) {
                int i = index;
                futures.add(executor.submit(() -> {
                    start.await(10, TimeUnit.SECONDS);
                    try {
                        return task.apply(i);
                    } catch (TriageProblem rejected) {
                        return null;
                    }
                }));
            }
            var successes = new ArrayList<Receipt>();
            for (var future : futures) {
                var receipt = future.get(15, TimeUnit.SECONDS);
                if (receipt != null) successes.add(receipt);
            }
            return successes;
        } finally {
            executor.shutdownNow();
        }
    }

    private List<Slot> tomorrow(long department) {
        return service.available(department).stream().filter(s -> s.date().equals(today.plusDays(1))).toList();
    }

    private void unavailable(long department, long id) {
        assertThatThrownBy(() -> service.book(uuid(), uuid(), department, id))
                .isInstanceOf(TriageProblem.class).hasMessageContaining("号源");
    }

    private int bookings() {
        return db.queryForObject("SELECT COUNT(*) FROM triage_booking", Integer.class);
    }

    private int remaining(Slot slot) {
        return db.queryForObject("SELECT remaining FROM triage_slot WHERE id = ?", Integer.class, slot.id());
    }

    private static String uuid() {
        return UUID.randomUUID().toString();
    }
}
