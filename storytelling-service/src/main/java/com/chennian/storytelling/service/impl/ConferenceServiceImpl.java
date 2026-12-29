package com.chennian.storytelling.service.impl;

import com.chennian.storytelling.bean.dto.ConferenceDTO.*;
import com.chennian.storytelling.bean.enums.ConferenceEnum.MediaType;
import com.chennian.storytelling.bean.enums.ConferenceEnum.QualityLevel;
import com.chennian.storytelling.service.ConferenceServiceEnhanced;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.web.socket.*;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.io.IOException;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** REST admits users; signalling can only attach the admitted user to the same room. */
public abstract class ConferenceServiceImpl extends TextWebSocketHandler implements ConferenceServiceEnhanced {
    protected static final class Room {
        final RoomInfo info;
        final String passwordHash;
        final Map<String, ParticipantInfo> members = new LinkedHashMap<>();
        final Map<String, WebSocketSession> sockets = new HashMap<>();
        QualityLevel quality = QualityLevel.MEDIUM;
        boolean recording;

        Room(RoomInfo info, String passwordHash) {
            this.info = info;
            this.passwordHash = passwordHash;
        }

        void requireHost(String user) {
            if (!info.getHostId().equals(user)) throw new SecurityException("仅主持人可以操作");
        }

        void requireOpen() {
            if (Set.of("ENDED", "CLOSED", "CANCELLED").contains(info.getStatus())) {
                throw new ConcurrentModificationException("会议已结束");
            }
        }
    }

    private record Ticket(String room, String user, String peer, Instant expires) {}
    private final Map<String, Ticket> tickets = new ConcurrentHashMap<>();
    protected final Map<String, Room> rooms = new ConcurrentHashMap<>();
    protected final ConferenceRoomStore store;
    private static final ObjectMapper JSON = new ObjectMapper();

    protected ConferenceServiceImpl(ConferenceRoomStore store) { this.store = store; }

    protected Room find(String id) {
        return rooms.computeIfAbsent(id, key -> {
            var saved = store.find(key);
            return saved == null ? null : new Room(saved.info(), saved.passwordHash());
        });
    }

    protected Room require(String roomId) {
        Room room = find(roomId);
        if (room == null) throw new NoSuchElementException();
        return room;
    }

    @Override
    public String issueTicket(String roomId, String userId) {
        Room room = require(roomId);
        synchronized (room) {
            room.requireOpen();
            ParticipantInfo member = room.members.get(userId);
            if (member == null) throw new SecurityException("请先加入会议");
            String ticket = UUID.randomUUID().toString();
            Instant now = Instant.now();
            tickets.values().removeIf(t -> !t.expires().isAfter(now) || t.peer().equals(member.getPeerId()));
            tickets.put(ticket, new Ticket(roomId, userId, member.getPeerId(), now.plusSeconds(30)));
            return ticket;
        }
    }

    public boolean consumeTicket(String roomId, String value, Map<String, Object> attributes) {
        Ticket ticket = value == null ? null : tickets.remove(value);
        if (ticket == null || !ticket.room().equals(roomId) || !ticket.expires().isAfter(Instant.now())) return false;
        Room room = rooms.get(roomId);
        if (room == null) return false;
        synchronized (room) {
            var member = room.members.get(ticket.user());
            if (member == null || !ticket.peer().equals(member.getPeerId())) return false;
            attributes.put("roomId", roomId);
            attributes.put("userId", ticket.user());
            attributes.put("peerId", ticket.peer());
            return true;
        }
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) throws IOException {
        String roomId = (String) session.getAttributes().get("roomId");
        String user = (String) session.getAttributes().get("userId");
        Room room = roomId == null ? null : rooms.get(roomId);
        if (room == null || user == null) { session.close(CloseStatus.POLICY_VIOLATION); return; }
        try {
            JsonNode data = JSON.readTree(message.getPayload());
            synchronized (room) {
                ParticipantInfo member = room.members.get(user);
                if (member == null || !member.getPeerId().equals(session.getAttributes().get("peerId")) ||
                        !data.path("roomId").asText(roomId).equals(roomId)) {
                    session.close(CloseStatus.POLICY_VIOLATION);
                    return;
                }
                String type = data.path("type").asText();
                String peer = member.getPeerId();
                if ("join".equals(type)) {
                    attach(room, member, session);
                    return;
                }
                if (!current(room, user, session)) { session.close(CloseStatus.POLICY_VIOLATION); return; }
                switch (type) {
                    case "leave" -> leaveRoom(roomId, user);
                    case "offer", "answer", "ice_candidate" -> {
                        String target = data.path("targetPeerId").asText();
                        String field = "ice_candidate".equals(type) ? "candidate" : type;
                        if (!data.hasNonNull(field) || target.equals(peer)) return;
                        room.members.values().stream().filter(p -> p.getPeerId().equals(target)).findFirst()
                                .ifPresent(p -> send(room.sockets.get(p.getUserId()), Map.of("type", type,
                                        "peerId", peer, field, data.get(field), "displayName", member.getDisplayName())));
                    }
                    case "chat_message" -> sendRoomMessage(roomId, user, data.path("content").asText());
                    case "media_state_change" -> updateParticipantMediaStatus(roomId, user,
                            MediaType.valueOf(data.path("mediaType").asText().toUpperCase(Locale.ROOT)),
                            data.path("enabled").asBoolean());
                    default -> send(session, Map.of("type", "error", "message", "未知信令"));
                }
            }
        } catch (IllegalArgumentException | com.fasterxml.jackson.core.JsonProcessingException e) {
            send(session, Map.of("type", "error", "message", "消息格式不正确"));
        }
    }

    private void attach(Room room, ParticipantInfo member, WebSocketSession raw) {
        String user = member.getUserId();
        if (current(room, user, raw)) return;
        WebSocketSession socket = new ConcurrentWebSocketSessionDecorator(raw, 5000, 256 * 1024);
        WebSocketSession previous = room.sockets.put(user, socket);
        if (previous != null) {
            close(previous);
            broadcast(room, user, Map.of("type", "peer_left", "peerId", member.getPeerId()));
        }
        send(socket, Map.of("type", "room_joined", "roomId", room.info.getRoomId(),
                "peerId", member.getPeerId(), "peers", room.sockets.size(), "isHost", member.getIsHost()));
        room.sockets.forEach((otherUser, other) -> {
            if (otherUser.equals(user)) return;
            ParticipantInfo participant = room.members.get(otherUser);
            // Only the existing peer initiates the offer to avoid competing negotiations.
            send(other, Map.of("type", "new_peer", "peerId", member.getPeerId(),
                    "displayName", member.getDisplayName(), "initiator", true));
            send(socket, Map.of("type", "new_peer", "peerId", participant.getPeerId(),
                    "displayName", participant.getDisplayName(), "initiator", false));
        });
    }

    private boolean current(Room room, String user, WebSocketSession session) {
        WebSocketSession socket = room.sockets.get(user);
        return socket != null && socket.getId().equals(session.getId());
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        String id = (String) session.getAttributes().get("roomId");
        String user = (String) session.getAttributes().get("userId");
        Room room = id == null ? null : rooms.get(id);
        if (room == null) return;
        synchronized (room) {
            if (current(room, user, session)) leaveRoom(id, user);
        }
    }

    protected static void broadcast(Room room, String except, Map<String, Object> message) {
        new HashMap<>(room.sockets).forEach((id, socket) -> { if (!id.equals(except)) send(socket, message); });
    }

    protected static void send(WebSocketSession session, Map<String, Object> data) {
        if (session == null || !session.isOpen()) return;
        try { session.sendMessage(new TextMessage(JSON.writeValueAsString(data))); }
        catch (IOException | IllegalStateException e) { close(session); }
    }

    protected static void close(WebSocketSession session) {
        if (session == null || !session.isOpen()) return;
        try { session.close(CloseStatus.NORMAL); } catch (IOException ignored) { /* disconnected */ }
    }
}
