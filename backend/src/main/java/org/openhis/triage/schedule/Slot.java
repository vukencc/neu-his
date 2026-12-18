// Codex 辅助实现。挂号费用只展示，不收取费用。
package org.openhis.triage.schedule;

import java.math.BigDecimal;
import java.time.LocalDate;

public record Slot(long id, long departmentId, String doctorName, String title, String specialty,
                   LocalDate date, String period, int remaining, BigDecimal fee) {}
