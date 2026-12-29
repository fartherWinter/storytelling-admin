package com.chennian.storytelling.workflow.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;

/** Dynamic form schemas are stored as JSON. Revisions never replace the original submission. */
@Repository
@RequiredArgsConstructor
class WorkflowDocuments {
    private static final TypeReference<Map<String, Object>> MAP = new TypeReference<>() {};
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;

    Map<String, Object> get(String kind, String id) {
        return jdbc.query("select payload from wf_document where kind=? and doc_id=?",
                (rs, row) -> decode(rs.getString(1)), kind, id).stream().findFirst().orElse(null);
    }

    void put(String kind, String id, String parentId, Map<String, ?> document) {
        String value = encode(document);
        jdbc.update("""
                insert into wf_document (kind,doc_id,parent_id,payload) values (?,?,?,?)
                on duplicate key update parent_id=?,payload=?
                """, kind, id, parentId, value, parentId, value);
        if (kind.equals("data")) {
            jdbc.update("insert into wf_form_revision(form_id,actor_id,payload) values (?,?,?)",
                    id, document.get("updateUserId") == null ? document.get("createUserId") : document.get("updateUserId"), value);
        }
    }

    List<Map<String, Object>> list(String kind, String parentId, int offset, int size) {
        if (offset < 0 || size < 1) throw new IllegalArgumentException("分页参数无效");
        return jdbc.query("""
                select payload from wf_document where kind=? and (? is null or parent_id=?)
                order by doc_id limit ? offset ?
                """, (rs, row) -> decode(rs.getString(1)), kind, parentId, parentId, size, offset);
    }

    void remove(String kind, String id) {
        if (jdbc.update("delete from wf_document where kind=? and doc_id=?", kind, id) != 1) {
            throw new IllegalArgumentException("指定的表单或模板不存在");
        }
    }

    long count(String kind, String parentId) {
        return jdbc.queryForObject("select count(*) from wf_document where kind=? and parent_id=?",
                Long.class, kind, parentId);
    }

    List<Map<String, Object>> history(String id) {
        return jdbc.query("select payload from wf_form_revision where form_id=? order by revision_id",
                (rs, row) -> decode(rs.getString(1)), id);
    }

    private String encode(Map<String, ?> document) {
        try {
            return json.writeValueAsString(document);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("表单数据格式不正确", e);
        }
    }

    private Map<String, Object> decode(String value) {
        try {
            return json.readValue(value, MAP);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("无法读取表单记录", e);
        }
    }
}
