// Codex 辅助实现。所有时间条件由服务端提供，余号仅允许原子扣减。
package org.openhis.triage.schedule;

import org.apache.ibatis.annotations.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

@Mapper
interface ScheduleMapper {
    record Shift(long id, long departmentId, String departmentName, String doctorName, String title,
                 String specialty, LocalDate date, LocalTime start, LocalTime end, int remaining, BigDecimal fee) {}

    @Select("SELECT id FROM department WHERE id = #{departmentId} AND delmark = 1 FOR UPDATE")
    Long lockDepartment(long departmentId);

    // 仅创建缺失的班次。按科室锁定后写入，避免跨日刷新时产生重复排班。
    @Insert("""
        INSERT INTO triage_slot (doctor_id, slot_date, remaining)
        SELECT d.id, #{date}, d.capacity
        FROM triage_doctor d
        LEFT JOIN triage_slot s ON s.doctor_id = d.id AND s.slot_date = #{date}
        WHERE d.department_id = #{departmentId} AND d.enabled = 1 AND s.id IS NULL
        """)
    int addMissing(@Param("departmentId") long departmentId, @Param("date") LocalDate date);

    String SHIFT = """
        SELECT s.id, d.department_id, p.dept_name, d.doctor_name, d.job_title, d.specialty,
               s.slot_date, d.start_time, d.end_time, s.remaining, d.fee
        FROM triage_slot s
        JOIN triage_doctor d ON d.id = s.doctor_id
        JOIN department p ON p.id = d.department_id
        WHERE d.department_id = #{departmentId} AND p.delmark = 1
          AND d.enabled = 1 AND s.enabled = 1 AND s.remaining > 0
        """;

    @Select(SHIFT + """
          AND s.slot_date BETWEEN #{today} AND #{last}
        ORDER BY s.slot_date, d.start_time, s.id
        """)
    List<Shift> candidates(@Param("departmentId") long departmentId,
                           @Param("today") LocalDate today, @Param("last") LocalDate last);

    @Select(SHIFT + " AND s.id = #{slotId} FOR UPDATE")
    Shift lockSlot(@Param("departmentId") long departmentId, @Param("slotId") long slotId);

    @Update("UPDATE triage_slot SET remaining = remaining - 1 WHERE id = #{slotId} AND enabled = 1 AND remaining > 0")
    int reserve(long slotId);

    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    @Select("""
        SELECT receipt_no, slot_id, doctor_name, department_name, slot_date, slot_period, fee
        FROM triage_booking
        WHERE owner_key = #{owner} AND confirmation_id = #{confirmation}
          AND department_id = #{departmentId} AND slot_id = #{slotId}
        """)
    Receipt receipt(@Param("owner") String owner, @Param("confirmation") String confirmation,
                    @Param("departmentId") long departmentId, @Param("slotId") long slotId);

    @Insert("""
        INSERT INTO triage_booking (receipt_no, owner_key, confirmation_id, department_id, slot_id,
                                    doctor_name, department_name, slot_date, slot_period, fee)
        VALUES (#{r.number}, #{owner}, #{confirmation}, #{departmentId}, #{r.slotId},
                #{r.doctorName}, #{r.departmentName}, #{r.date}, #{r.period}, #{r.fee})
        """)
    int insert(@Param("owner") String owner, @Param("confirmation") String confirmation,
               @Param("departmentId") long departmentId, @Param("r") Receipt receipt);
}
