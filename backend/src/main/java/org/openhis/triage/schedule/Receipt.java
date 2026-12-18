// Codex 辅助实现。回执只含挂号信息，不含会话标识、确认凭据或症状。
package org.openhis.triage.schedule;

import java.math.BigDecimal;
import java.time.LocalDate;

public record Receipt(String number, long slotId, String doctorName, String departmentName,
                      LocalDate date, String period, BigDecimal fee) {}
