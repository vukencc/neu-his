// Codex 辅助生成，验证数据库、MyBatis、Spring MVC 和权限过滤器的完整链路。
package org.openhis;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ActiveProfiles("test")
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:department_test;MODE=MySQL")
@AutoConfigureMockMvc
class DepartmentApiTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;

    @Test
    @Transactional
    void returnsOnlyActiveDepartmentsFromDatabaseInIdOrder() throws Exception {
        db.update("UPDATE department SET dept_name = ? WHERE id = ?", "模拟科室", 1);
        mvc.perform(get("/api/v1/departments"))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        [{"id":1,"name":"模拟科室"},{"id":2,"name":"外科"},{"id":3,"name":"皮肤科"},
                         {"id":4,"name":"耳鼻喉科"},{"id":5,"name":"眼科"},{"id":6,"name":"口腔科"}]
                        """, JsonCompareMode.STRICT));
    }

    @Test
    void exposesOnlyTheHealthStatus() throws Exception {
        mvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(content().json("{\"status\":\"UP\"}", JsonCompareMode.STRICT));
    }

    @Test
    void rejectsNonPublicPathsAndDepartmentWrites() throws Exception {
        mvc.perform(get("/api/v1/patients")).andExpect(status().isForbidden());
        mvc.perform(get("/actuator/env")).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/departments")).andExpect(status().isForbidden());
    }
}
