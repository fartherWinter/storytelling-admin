package com.chennian.storytelling.service.impl;

import com.chennian.storytelling.bean.dto.ConferenceDTO.RoomInfo;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/** Only durable room attributes and chat are stored; peers have to reconnect after restart. */
@Repository
public class ConferenceRoomStore {
    public record SavedRoom(RoomInfo info, String passwordHash) {}

    private final JdbcTemplate db;
    private final ObjectMapper json = new ObjectMapper().registerModule(new JavaTimeModule());

    public ConferenceRoomStore(JdbcTemplate db) { this.db = db; }

    public void insert(RoomInfo info, String passwordHash) {
        try {
            db.update("insert into conference_room(room_id,host_id,room_name,status,password_hash,details,created_at) values(?,?,?,?,?,?,?)",
                    info.getRoomId(), info.getHostId(), info.getName(), info.getStatus(), passwordHash,
                    json.writeValueAsString(info), info.getCreatedAt());
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("无法保存会议资料", e);
        }
    }

    public SavedRoom find(String roomId) {
        return db.query("select details, status, password_hash from conference_room where room_id=?", rs -> {
            if (!rs.next()) return null;
            try {
                RoomInfo room = json.readValue(rs.getString("details"), RoomInfo.class);
                room.setStatus(rs.getString("status"));
                return new SavedRoom(room, rs.getString("password_hash"));
            } catch (JsonProcessingException e) {
                throw new IllegalStateException("无法读取会议资料", e);
            }
        }, roomId);
    }

    public void changeStatus(String id, String status) {
        db.update("update conference_room set status=? where room_id=?", status, id);
    }

    public List<String> recent(String status, String host, String keyword, int page, int size) {
        return db.queryForList("""
                select room_id from conference_room where (? is null or status=?) and (? is null or host_id=?)
                and (? is null or room_name like concat('%',?,'%')) order by created_at desc,room_id limit ? offset ?
                """, String.class, status, status, host, host, keyword, keyword, size, (long) (page - 1) * size);
    }

    public long count(boolean today) {
        return db.queryForObject("select count(*) from conference_room" + (today ? " where created_at>=current_date" : ""), Long.class);
    }

    public void message(String room, String user, String name, String content, long sentAt) {
        db.update("insert into conference_message(room_id,user_id,display_name,content,sent_at) values(?,?,?,?,?)",
                room, user, name, content, sentAt);
    }

    public List<Map<String, Object>> history(String room, int limit) {
        List<Map<String, Object>> messages = db.queryForList("""
                select user_id as senderId,display_name as senderName,content,sent_at as timestamp
                from conference_message where room_id=? order by message_id desc limit ?
                """, room, Math.max(1, Math.min(limit, 100)));
        Collections.reverse(messages);
        return messages;
    }
}
