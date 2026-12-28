// Codex 辅助实现。回环教学单机的短时会话。只存随机能力凭据的摘要，不保留原始对话。
package org.openhis.triage;

import org.openhis.outpatient.department.Department;
import org.openhis.triage.schedule.Receipt;
import org.openhis.triage.schedule.Slot;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

@Component
@EnableScheduling
class TriageSessions {
    enum Phase { ASKING, RECOMMENDED, CHOOSING, PENDING, BOOKED, URGENT }
    record State(int revision, Phase phase, String question, String symptom, String duration, String extra,
                 Department recommended, Department department, List<Department> departments, List<Slot> slots,
                 Slot selected, String confirmationId, Receipt receipt) {}
    record Start(String token, State state) {
        @Override public String toString() { return "Start[redacted]"; }
    }

    static final class Session {
        final UUID modelConversation = UUID.randomUUID();
        final String owner = UUID.randomUUID().toString();
        volatile Instant expires = Instant.now().plus(TTL);
        int revision;
        Phase phase = Phase.ASKING;
        String question;
        Interview answers = Interview.EMPTY;
        List<Department> departments = List.of();
        Department recommended;
        Department department;
        List<Slot> slots = List.of();
        Slot selected;
        String confirmation;
        Receipt receipt;

        State snapshot() {
            return new State(revision,phase,question,answers.symptom(),answers.duration(),answers.extra(),
                    recommended,department,departments,slots,selected,confirmation,receipt);
        }
        State move(Phase stage,String prompt) {
            phase=stage;
            question=prompt;
            revision++;
            return snapshot();
        }
        void expect(int version,Phase... allowed) {
            if (version!=revision) throw new TriageProblem(409,"STALE_REVISION","会话已变更，请刷新后重试");
            if (!List.of(allowed).contains(phase)) throw new TriageProblem(409,"INVALID_PHASE","请按问询顺序操作");
        }
    }

    static final Duration TTL=Duration.ofMinutes(30);
    private final Map<String,Session> sessions=new ConcurrentHashMap<>();
    private final SecureRandom random=new SecureRandom();

    synchronized Start create(Session session, String question) {
        if (sessions.size()>=512) throw new TriageProblem(429,"BUSY","当前会话较多，请稍后重试");
        byte[] bytes=new byte[32];
        random.nextBytes(bytes);
        var token=Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        session.expires=Instant.now().plus(TTL);
        session.question=question;
        sessions.put(key(token),session);
        return new Start(token,session.snapshot());
    }

    <T> T use(String auth,Function<Session,T> action) {
        String id=read(auth);
        var session=sessions.get(id);
        if (session==null) throw unauthorized();
        synchronized (session) {
            if (sessions.get(id)!=session || !session.expires.isAfter(Instant.now())) {
                sessions.remove(id,session);
                throw unauthorized();
            }
            session.expires=Instant.now().plus(TTL);
            return action.apply(session);
        }
    }

    void end(String auth) {
        use(auth,session -> sessions.remove(read(auth),session));
    }

    @Scheduled(fixedDelay=60000)
    void expire() {
        sessions.forEach((id,s) -> {
            if (!s.expires.isAfter(Instant.now())) synchronized (s) {
                if (!s.expires.isAfter(Instant.now())) sessions.remove(id,s);
            }
        });
    }

    private static String read(String auth) {
        if (auth==null || !auth.matches("(?i:Bearer) [A-Za-z0-9_-]{43}")) throw unauthorized();
        return key(auth.substring(7));
    }
    private static String key(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
    private static TriageProblem unauthorized() {
        return new TriageProblem(401,"SESSION_EXPIRED","会话无效或已过期，请重新开始");
    }
}
