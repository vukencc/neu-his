// Codex 辅助实现。模拟导诊按中国标准时间展示未来班次，由服务端复核号源和确认归属。
package org.openhis.triage.schedule;

import org.openhis.triage.TriageProblem;
import org.openhis.outpatient.department.Department;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;

@Service
public class ScheduleService {
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    private final ScheduleMapper mapper;

    public ScheduleService(ScheduleMapper mapper) {
        this.mapper = mapper;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public List<Slot> available(long departmentId) {
        if (mapper.lockDepartment(departmentId) == null) return List.of();
        var today = LocalDateTime.now(ZONE).toLocalDate();
        for (int offset = 0; offset <= 2; offset++) mapper.addMissing(departmentId, today.plusDays(offset));
        var candidates = mapper.candidates(departmentId, today, today.plusDays(2));
        var now = LocalDateTime.now(ZONE);
        return candidates.stream().filter(s -> open(s, now))
                .map(s -> new Slot(s.id(), s.departmentId(), s.doctorName(), s.title(), s.specialty(),
                        s.date(), period(s), s.remaining(), s.fee())).toList();
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    Receipt book(String ownerKey, String confirmationId, long departmentId, long slotId) {
        return reserve(ownerKey, confirmationId, departmentId, slotId, null, null);
    }

    // 二次确认必须传入服务端在展示确认页时保存的班次快照。
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Receipt book(String ownerKey, String confirmationId, Department department, Slot expected) {
        if (expected == null || expected.departmentId() != department.id()) throw unavailable();
        return reserve(ownerKey, confirmationId, department.id(), expected.id(), expected, department.name());
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    Receipt book(String ownerKey, String confirmationId, long departmentId, Slot expected) {
        if (expected == null || expected.departmentId() != departmentId) throw unavailable();
        return reserve(ownerKey, confirmationId, departmentId, expected.id(), expected, null);
    }

    private Receipt reserve(String ownerKey, String confirmationId, long departmentId, long slotId, Slot expected, String departmentName) {
        String owner = uuid(ownerKey);
        String confirmation = uuid(confirmationId);
        // 同一科室的并发请求按顺序取得锁。锁后先读回执，最后一号成功后重试也可取回。
        Long department = mapper.lockDepartment(departmentId);
        Receipt prior = mapper.receipt(owner, confirmation, departmentId, slotId);
        if (prior != null) return prior;
        if (department == null) throw unavailable();
        var shift = mapper.lockSlot(departmentId, slotId);
        if (shift == null || !open(shift, LocalDateTime.now(ZONE))
                || (departmentName != null && !departmentName.equals(shift.departmentName()))
                || (expected != null && !matches(shift, expected)) || mapper.reserve(slotId) != 1) {
            throw unavailable();
        }
        Receipt receipt = new Receipt("GH-" + UUID.randomUUID().toString().replace("-", ""), slotId,
                shift.doctorName(), shift.departmentName(), shift.date(), period(shift), shift.fee());
        try {
            if (mapper.insert(owner, confirmation, departmentId, receipt) != 1) throw unavailable();
        } catch (DuplicateKeyException duplicate) {
            // 所有者或确认编号已关联其他挂号。抛出异常让事务回滚本次扣号。
            throw new TriageProblem(409, "BOOKING_CONFLICT", "本次会话或确认已用于其他挂号");
        }
        return receipt;
    }

    private static boolean matches(ScheduleMapper.Shift current, Slot expected) {
        // 余号可随其他用户挂号而减少，锁内只要求当前仍有号。
        return current.id() == expected.id() && current.departmentId() == expected.departmentId()
                && current.doctorName().equals(expected.doctorName()) && current.title().equals(expected.title())
                && current.specialty().equals(expected.specialty()) && current.date().equals(expected.date())
                && period(current).equals(expected.period()) && expected.fee() != null
                && current.fee().compareTo(expected.fee()) == 0;
    }

    private static boolean open(ScheduleMapper.Shift shift, LocalDateTime now) {
        return shift.date().atTime(shift.start()).isAfter(now)
                && !shift.date().isAfter(now.toLocalDate().plusDays(2));
    }

    private static String period(ScheduleMapper.Shift shift) {
        return (shift.start().getHour() < 12 ? "上午 " : "下午 ")
                + TIME.format(shift.start()) + "–" + TIME.format(shift.end());
    }

    private static String uuid(String value) {
        try {
            String normalized = UUID.fromString(value == null ? "" : value).toString();
            if (normalized.equalsIgnoreCase(value)) return normalized;
        } catch (IllegalArgumentException ignored) {
            // 统一返回固定错误文案，不回显原值。
        }
        throw new TriageProblem(400, "BAD_CONFIRMATION", "确认信息无效");
    }

    private static TriageProblem unavailable() {
        return new TriageProblem(409, "SLOT_UNAVAILABLE", "当前号源已不可用，请重新选择");
    }
}
