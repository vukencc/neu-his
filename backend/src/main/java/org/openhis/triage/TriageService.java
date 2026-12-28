// Codex 辅助实现。模型只提问和选择候选，排班、确认归属与最终挂号由服务端控制。
package org.openhis.triage;

import org.openhis.outpatient.department.Department;
import org.openhis.outpatient.department.DepartmentCatalog;
import org.openhis.triage.model.TriageModel;
import org.openhis.triage.schedule.ScheduleService;
import org.openhis.triage.schedule.Slot;
import org.springframework.stereotype.Service;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.openhis.triage.TriageSessions.*;
import static org.openhis.triage.TriageSessions.Phase.*;

@Service
class TriageService {
    private final TriageSessions sessions;
    private final TriageModel model;
    private final DepartmentCatalog catalog;
    private final ScheduleService schedule;

    TriageService(TriageSessions sessions,TriageModel model,DepartmentCatalog catalog,ScheduleService schedule) {
        this.sessions=sessions;
        this.model=model;
        this.catalog=catalog;
        this.schedule=schedule;
    }

    Start start() {
        var s = new Session();
        return sessions.create(s, model.question("", "", s.modelConversation));
    }

    State message(String auth,int revision,String text) {
        return sessions.use(auth,s -> {
            s.expect(revision,ASKING);
            var line=Interview.clean(text);
            if (Interview.urgent(line)) {
                return s.move(URGENT,"请停止线上导诊。如遇紧急情况，请立即寻求急救帮助，中国大陆请拨打 120。");
            }
            var next=s.answers.answer(line);
            if (!next.ready()) {
                String question=model.question(next.symptom(),next.duration(), s.modelConversation);
                s.answers=next;
                return s.move(ASKING,question);
            }
            long id=model.recommend(next.symptom(),next.duration(),next.extra(), s.modelConversation);
            var current=List.copyOf(catalog.listActive());
            var recommended=current.stream().filter(d -> d.id()==id).findFirst()
                    .orElseThrow(() -> new TriageProblem(502,"MODEL_INVALID","推荐科室暂不可用，请重试"));
            s.answers=next;
            s.recommended=recommended;
            s.departments=current;
            return s.move(RECOMMENDED,"请确认建议的科室，也可以自主改选。");
        });
    }

    State selectDepartment(String auth,int revision,long id) {
        return sessions.use(auth,s -> {
            s.expect(revision,RECOMMENDED,CHOOSING,PENDING);
            Department choice=s.departments.stream().filter(d -> d.id()==id).findFirst()
                    .orElseThrow(() -> new TriageProblem(400,"INVALID_DEPARTMENT","请选择列表中的科室"));
            List<Slot> available=schedule.available(id);
            var a=s.answers;
            List<Long> ranked=available.isEmpty()?List.of():model.rank(a.symptom(),a.duration(),a.extra(),available, s.modelConversation);
            Map<Long,Slot> byId=available.stream().collect(Collectors.toMap(Slot::id,Function.identity()));
            if (ranked.size()!=byId.size() || !byId.keySet().equals(new HashSet<>(ranked)))
                throw new TriageProblem(502,"MODEL_INVALID","排班结果无效，请刷新");
            s.slots=ranked.stream().map(byId::get).toList();
            s.department=choice;
            s.selected=null;
            s.confirmation=null;
            return s.move(CHOOSING,s.slots.isEmpty()?"暂无可约号源，请刷新或改选科室。":"请选择医生和出诊时间。");
        });
    }

    State selectSlot(String auth,int revision,long slotId) {
        return sessions.use(auth,s -> {
            s.expect(revision,CHOOSING,PENDING);
            if (s.slots.stream().noneMatch(item -> item.id()==slotId))
                throw new TriageProblem(400,"INVALID_SLOT","请选择当前科室提供的号源");
            var live=schedule.available(s.department.id()).stream().filter(item -> item.id()==slotId).findFirst();
            if (live.isEmpty()) throw invalidate(s);
            s.selected=live.get();
            s.confirmation=UUID.randomUUID().toString();
            return s.move(PENDING,"请核对预约信息。确认后才会提交模拟挂号。");
        });
    }

    State confirm(String auth,int revision,String confirmationId,boolean confirmed) {
        return sessions.use(auth,s -> {
            if (!confirmed || confirmationId==null || !confirmationId.equals(s.confirmation))
                throw new TriageProblem(409,"BAD_CONFIRMATION","确认信息无效，请重新核对号源");
            if (s.phase==BOOKED && (revision==s.revision-1 || revision==s.revision)) return s.snapshot();
            s.expect(revision,PENDING);
            var chosen=s.selected;
            // 严格解析模型原生 tool_calls，只有唯一允许的工具与指定班次匹配才执行。
            String call=model.bookingTool(chosen.id(), s.modelConversation);
            if (call==null || call.isBlank()) throw new TriageProblem(502,"MODEL_INVALID","未收到有效的挂号调用");
            try {
                s.receipt=schedule.book(s.owner,s.confirmation,s.department,chosen);
            } catch (TriageProblem e) {
                if (e.code().equals("SLOT_UNAVAILABLE")) throw invalidate(s);
                throw e;
            }
            return s.move(BOOKED,"模拟挂号成功，请保存本次回执。");
        });
    }

    private static TriageProblem invalidate(Session s) {
        s.selected=null;
        s.confirmation=null;
        s.slots=List.of();
        s.move(CHOOSING,"当前号源已失效，请刷新排班。");
        return new TriageProblem(409,"SLOT_UNAVAILABLE","当前号源已失效，请刷新排班");
    }
}
