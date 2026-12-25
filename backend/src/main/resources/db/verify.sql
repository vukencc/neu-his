-- Codex 辅助编写。启动时仅检查表、关键字段和锁定读权限，不写数据、不锁定业务行。
SELECT p.id, d.id, s.remaining
FROM department p
JOIN triage_doctor d ON d.department_id = p.id
JOIN triage_slot s ON s.doctor_id = d.id
WHERE 1 = 0 FOR UPDATE;

SELECT receipt_no, owner_key, confirmation_id, slot_id, fee
FROM triage_booking WHERE 1 = 0;
