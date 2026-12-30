package com.chennian.storytelling.service.impl;

import com.chennian.security.admin.util.SecurityUtils;
import com.chennian.storytelling.bean.dto.ConferenceDTO.*;
import com.chennian.storytelling.bean.enums.ConferenceEnum.*;
import org.springframework.beans.BeanUtils;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.socket.WebSocketSession;

import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

@Service
public class ConferenceServiceEnhancedImpl extends ConferenceServiceImpl {
    private final BCryptPasswordEncoder passwords = new BCryptPasswordEncoder();

    public ConferenceServiceEnhancedImpl(ConferenceRoomStore store) { super(store); }

    @Override
    public String createRoom(String name, boolean isPrivate, String password) {
        CreateRoomRequest request = new CreateRoomRequest();
        request.setName(name);
        request.setIsPrivate(isPrivate);
        request.setPassword(password);
        return createRoomEnhanced(request).getRoomId();
    }

    @Override
    public RoomInfo createRoomEnhanced(CreateRoomRequest request) {
        RoomInfo info = new RoomInfo();
        BeanUtils.copyProperties(request, info);
        info.setRoomId(UUID.randomUUID().toString());
        info.setHostId(SecurityUtils.getUserId().toString());
        info.setCreatedAt(LocalDateTime.now());
        info.setStatus("WAITING");
        info.setIsPrivate(Boolean.TRUE.equals(request.getIsPrivate()));
        if (info.getIsPrivate() && (request.getPassword() == null || request.getPassword().isBlank())) {
            throw new IllegalArgumentException("私密房间必须设置密码");
        }
        String hash = info.getIsPrivate() ? passwords.encode(request.getPassword()) : null;
        store.insert(info, hash);
        Room room = new Room(info, hash);
        rooms.put(info.getRoomId(), room);
        return snapshot(room);
    }

    private RoomInfo snapshot(Room room) {
        synchronized (room) {
            RoomInfo copy = new RoomInfo();
            BeanUtils.copyProperties(room.info, copy);
            copy.setParticipants(room.members.values().stream().map(this::copyMember).toList());
            copy.setActiveUsers(copy.getParticipants().size());
            return copy;
        }
    }

    private ParticipantInfo copyMember(ParticipantInfo member) {
        ParticipantInfo copy = new ParticipantInfo();
        BeanUtils.copyProperties(member, copy);
        return copy;
    }

    private void transition(Room room, String status) {
        if (room.info.getStatus().equals(status)) return;
        store.changeStatus(room.info.getRoomId(), status);
        room.info.setStatus(status);
        broadcast(room, null, Map.of("type", "room_updated", "status", status));
        if ("ENDED".equals(status) || "CLOSED".equals(status)) {
            var sockets = List.copyOf(room.sockets.values());
            room.sockets.clear();
            room.members.clear();
            room.recording = false;
            // Let clients close after room_updated. An immediate close can overtake the final frame at the gateway.
            CompletableFuture.delayedExecutor(2, TimeUnit.SECONDS)
                    .execute(() -> sockets.forEach(ConferenceServiceImpl::close));
        }
    }

    @Override
    public boolean updateRoom(String id, RoomOperationRequest request) {
        Room room = require(id);
        synchronized (room) {
            room.requireHost(SecurityUtils.getUserId().toString());
            room.requireOpen();
            String next = switch (request.getOperation()) {
                case "START", "RESUME" -> "ACTIVE";
                case "PAUSE" -> "PAUSED";
                case "END" -> "ENDED";
                default -> throw new IllegalArgumentException("不支持的会议操作");
            };
            transition(room, next);
            return true;
        }
    }

    @Override
    public boolean closeRoom(String id, String operator) {
        Room room = require(id);
        synchronized (room) {
            room.requireHost(operator);
            transition(room, "CLOSED");
            return true;
        }
    }

    @Override
    public boolean verifyRoomPassword(String id, String password) {
        Room room = require(id);
        return !room.info.getIsPrivate() || password != null && passwords.matches(password, room.passwordHash);
    }

    @Override
    public ParticipantInfo joinRoom(String id, JoinRoomRequest request) {
        Room room = require(id);
        String user = request.getUserId();
        if (user == null || user.isBlank()) throw new SecurityException();
        boolean host = room.info.getHostId().equals(user);
        if (!host && !verifyRoomPassword(id, request.getPassword())) throw new SecurityException();
        synchronized (room) {
            room.requireOpen();
            if (room.members.containsKey(user)) return copyMember(room.members.get(user));
            if (room.members.size() >= room.info.getMaxParticipants()) {
                throw new ConcurrentModificationException("房间人数已满");
            }
            if ("WAITING".equals(room.info.getStatus())) transition(room, "ACTIVE");
            ParticipantInfo member = new ParticipantInfo();
            BeanUtils.copyProperties(request, member);
            member.setPeerId(UUID.randomUUID().toString());
            member.setJoinTime(LocalDateTime.now());
            member.setRole(host ? "HOST" : "PARTICIPANT");
            member.setIsHost(host);
            if (member.getDisplayName() == null) member.setDisplayName(user);
            room.members.put(user, member);
            return copyMember(member);
        }
    }

    @Override
    public boolean leaveRoom(String id, String user) {
        Room room = require(id);
        synchronized (room) {
            ParticipantInfo member = room.members.remove(user);
            if (member == null) return true; // WebSocket close and REST leave can arrive in either order.
            close(room.sockets.remove(user));
            broadcast(room, null, Map.of("type", "peer_left", "peerId", member.getPeerId()));
            if (room.members.isEmpty() && "ACTIVE".equals(room.info.getStatus())) transition(room, "WAITING");
            return true;
        }
    }

    @Override
    public boolean kickParticipant(String id, String user, String operator) {
        Room room = require(id);
        synchronized (room) {
            room.requireHost(operator);
            if (operator.equals(user)) throw new IllegalArgumentException("不能移除主持人");
            if (!room.members.containsKey(user)) throw new NoSuchElementException();
            send(room.sockets.get(user), Map.of("type", "kicked"));
            return leaveRoom(id, user);
        }
    }

    @Override public Object getRoomInfo(String id) { return getRoomDetails(id); }
    @Override public RoomInfo getRoomDetails(String id) { Room room = find(id); return room == null ? null : snapshot(room); }
    @Override public List<ParticipantInfo> getRoomParticipants(String id) { return snapshot(require(id)).getParticipants(); }
    @Override public List<RoomInfo> getRoomList(RoomListRequest request) {
        String host = Boolean.TRUE.equals(request.getOnlyMine()) ? SecurityUtils.getUserId().toString() : null;
        String status = Boolean.TRUE.equals(request.getOnlyActive()) ? "ACTIVE" : request.getStatus();
        return store.recent(status, host, request.getKeyword(), request.getPage(), request.getSize())
                .stream().map(this::getRoomDetails).filter(Objects::nonNull).toList();
    }

    @Override public Object getRecentRooms(int limit) {
        RoomListRequest request = new RoomListRequest();
        request.setSize(limit);
        return getRoomList(request);
    }

    @Override public List<RoomInfo> getUserRooms(String user) {
        return rooms.values().stream().map(this::snapshot).filter(r -> r.getHostId().equals(user)
                || r.getParticipants().stream().anyMatch(p -> p.getUserId().equals(user))).toList();
    }

    @Override public ConferenceStats getConferenceStats() {
        ConferenceStats stats = new ConferenceStats();
        stats.setTotalRooms(store.count(false));
        stats.setTodayNewRooms(store.count(true));
        var all = rooms.values().stream().map(this::snapshot).toList();
        stats.setActiveRooms(all.stream().filter(r -> r.getActiveUsers() > 0).count());
        stats.setTotalParticipants(all.stream().mapToLong(RoomInfo::getActiveUsers).sum());
        return stats;
    }

    @Override public boolean updateParticipantMediaStatus(String id, String user, MediaType type, boolean enabled) {
        Room room = require(id);
        synchronized (room) {
            ParticipantInfo member = room.members.get(user);
            if (member == null) return false;
            switch (type) {
                case AUDIO -> member.setAudioEnabled(enabled);
                case VIDEO -> member.setVideoEnabled(enabled);
                case SCREEN_SHARE -> member.setScreenShareEnabled(enabled);
                default -> throw new IllegalArgumentException("不支持的媒体类型");
            }
            broadcast(room, user, Map.of("type", "media_state_change", "mediaType", type.name().toLowerCase(Locale.ROOT),
                    "enabled", enabled, "peerId", member.getPeerId()));
            return true;
        }
    }

    @Override public boolean setParticipantRole(String id, String user, ParticipantRole role, String operator) {
        Room room = require(id);
        synchronized (room) {
            room.requireHost(operator);
            if (!room.members.containsKey(user) || role == ParticipantRole.HOST || operator.equals(user)) return false;
            room.members.get(user).setRole(role.name());
            return true;
        }
    }

    @Override public boolean checkRoomPermission(String id, String user, OperationType operation) {
        Room room = require(id);
        synchronized (room) {
            return room.info.getHostId().equals(user) || (room.members.containsKey(user) &&
                    (operation == OperationType.SEND_MESSAGE || operation == OperationType.TOGGLE_MEDIA));
        }
    }

    @Override public boolean sendRoomMessage(String id, String user, String message) {
        if (message == null || message.isBlank() || message.length() > 2000) throw new IllegalArgumentException("消息长度无效");
        Room room = require(id);
        synchronized (room) {
            ParticipantInfo member = room.members.get(user);
            if (member == null) throw new SecurityException();
            long sentAt = System.currentTimeMillis();
            store.message(id, user, member.getDisplayName(), message, sentAt);
            broadcast(room, null, Map.of("type", "chat_message", "senderId", member.getPeerId(), "userId", user,
                    "senderName", member.getDisplayName(), "content", message, "timestamp", sentAt));
            return true;
        }
    }

    @Override public List<Map<String, Object>> getRoomMessageHistory(String id, int limit) {
        Room room = require(id);
        synchronized (room) {
            if (!room.members.containsKey(SecurityUtils.getUserId().toString())) throw new SecurityException();
            return store.history(id, limit);
        }
    }

    @Override public boolean startRecording(String id, String operator) { return recording(id, operator, true); }
    @Override public boolean stopRecording(String id, String operator) { return recording(id, operator, false); }
    private boolean recording(String id, String operator, boolean value) {
        Room room = require(id);
        synchronized (room) {
            room.requireHost(operator);
            room.requireOpen();
            if (!Boolean.TRUE.equals(room.info.getRecordEnabled())) return false;
            room.recording = value;
            return true;
        }
    }
    @Override public boolean getRecordingStatus(String id) { Room room = require(id); synchronized (room) { return room.recording; } }
    @Override public boolean setRoomQuality(String id, QualityLevel quality, String operator) {
        Room room = require(id);
        synchronized (room) {
            room.requireHost(operator);
            room.quality = quality;
            return true;
        }
    }
    @Override public Map<String, Object> getRoomQualityStats(String id) {
        Room room = require(id);
        synchronized (room) { return Map.of("quality", room.quality.name(), "peers", room.sockets.size()); }
    }
}
