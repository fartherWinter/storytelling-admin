<template>
  <div class="video-conference-container">
    <header class="conference-header">
      <div class="room-title">
        <h2>{{ roomName }}</h2>
        <span class="status-chip" :class="{connected}" data-testid="connection-status">{{ connected ? '已连接' : '未连接' }}</span>
        <span v-if="host" class="muted">主持人</span>
      </div>
      <div class="room-info">
        <span class="muted">会议号 {{ roomId }}</span>
        <el-button @click="copyRoomLink">复制链接</el-button>
        <el-button v-if="host && can('conference:room:delete')" data-testid="close-room" type="danger" plain @click="endConference">结束会议</el-button>
      </div>
    </header>

    <el-alert v-if="errorText" :title="errorText" type="warning" :closable="false" />
    <div class="conference-main">
      <div class="video-grid">
        <div v-for="peer in peers" :key="peer.id" class="video-container">
          <video
            :id="`video-${peer.id}`"
            :ref="el => { if(el) videoRefs[peer.id] = el }"
            autoplay
            playsinline
            :muted="peer.isLocal"
          ></video>
          <span v-if="!peer.videoEnabled && !(peer.isLocal && isScreenSharing)" class="placeholder">
            {{ peer.displayName?.slice(0,1) }}
          </span>
          <div class="peer-info">
            <span>{{ peer.displayName }}</span>
            <div class="peer-status">
              <el-icon v-if="!peer.audioEnabled"><Mute /></el-icon>
              <el-icon v-if="!peer.videoEnabled"><Hide /></el-icon>
            </div>
          </div>
        </div>
      </div>

      <div class="conference-sidebar">
        <div class="participants-list">
          <h3>参会人 <span class="muted">{{ peers.length }}</span></h3>
          <ul>
            <li v-for="peer in peers" :key="peer.id" :class="{ 'is-local': peer.isLocal }">
              <span>{{ peer.displayName }}</span>
              <div class="peer-controls">
                <el-icon v-if="!peer.audioEnabled"><Mute /></el-icon>
                <el-icon v-if="!peer.videoEnabled"><Hide /></el-icon>
              </div>
            </li>
          </ul>
        </div>
        <div class="chat-panel">
          <h3>聊天</h3>
          <div class="chat-messages" ref="chatMessagesContainer" role="log" aria-label="会议消息">
            <p v-if="!chatMessages.length" class="muted">暂无消息</p>
            <div v-for="(message, index) in chatMessages" :key="index" class="chat-message" :class="{ 'is-local': message.senderId === localPeerId }">
              <div class="message-sender">{{ message.senderName }}</div>
              <div class="message-content">{{ message.content }}</div>
              <div class="message-time">{{ formatTime(message.timestamp) }}</div>
            </div>
          </div>
          <div class="chat-input">
            <el-input
              v-model="chatInput" data-testid="chat-input" maxlength="2000" :disabled="!connected"
              placeholder="输入消息，回车发送"
              @keyup.enter="sendChatMessage"
            ></el-input>
            <el-button type="primary" :disabled="!connected || !chatInput.trim()" @click="sendChatMessage">
              发送
            </el-button>
          </div>
        </div>
      </div>
    </div>

    <div class="conference-controls" role="group" aria-label="会议控制">
      <el-button 
        :type="audioEnabled ? 'default' : 'danger'" plain
        :title="audioEnabled ? '关闭麦克风' : '打开麦克风'"
        :aria-label="audioEnabled ? '关闭麦克风' : '打开麦克风'" @click="toggleAudio"
      >
        <el-icon><Microphone v-if="audioEnabled" /><Mute v-else /></el-icon>
        <span>{{ audioEnabled ? '麦克风' : '已静音' }}</span>
      </el-button>
      <el-button 
        :type="videoEnabled ? 'default' : 'danger'" plain
        :title="videoEnabled ? '关闭摄像头' : '打开摄像头'"
        :aria-label="videoEnabled ? '关闭摄像头' : '打开摄像头'" @click="toggleVideo"
      >
        <el-icon><VideoCamera v-if="videoEnabled" /><Hide v-else /></el-icon>
        <span>{{ videoEnabled ? '摄像头' : '相机已关' }}</span>
      </el-button>
      <el-button 
        type="primary"
        :title="isScreenSharing ? '停止共享屏幕' : '共享屏幕'"
        :aria-label="isScreenSharing ? '停止共享屏幕' : '共享屏幕'" @click="toggleScreenSharing"
      >
        <el-icon><Monitor /></el-icon>
        <span>{{ isScreenSharing ? '停止共享' : '共享屏幕' }}</span>
      </el-button>
      <el-button 
        type="danger"
        title="离开会议"
        aria-label="离开会议" data-testid="leave-room" @click="leaveConference"
      >
        <el-icon><SwitchButton /></el-icon>
        <span>离开会议</span>
      </el-button>
    </div>
  </div>
</template>

<script>
import { ref, onMounted, onBeforeUnmount, reactive, nextTick } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Microphone, Mute, VideoCamera, Hide, Monitor, SwitchButton } from '@element-plus/icons-vue'
import request from '@/utils/request'
import {can} from '@/utils/permission'
import { getRoom, joinRoom as admit, closeRoom, connectRoom, leaveRoom as release } from '@/api/conference'

export default {
  name: 'VideoConference',
  components: {
    Microphone,
    Mute,
    VideoCamera,
    Hide,
    Monitor,
    SwitchButton
  },
  setup() {
    const route = useRoute()
    const router = useRouter()

    
    // 状态变量
    const roomId = ref(route.params.roomId || 'default-room')
    const localPeerId = ref('')
    const peers = ref([])
    const videoRefs = reactive({})
    const audioEnabled = ref(true)
    const videoEnabled = ref(true)
    const isScreenSharing = ref(false)
    const chatMessages = ref([])
    const chatInput = ref('')
    const chatMessagesContainer = ref(null)
    
    // WebRTC相关变量
    let socket = null
    let localStream = null
    let screenStream = null
    let rtcPeerConnections = {}
    
    const connected = ref(false)
    const host = ref(false)
    const errorText = ref('')
    const roomName = ref('视频会议')
    let password = ''
    let stopped = false
    let retryTimer
    let retryCount = 0
    const pendingCandidates = new Map()

    onMounted(async () => {
      try {
        const [{ data: room }, { data: identity }] = await Promise.all([
          getRoom(roomId.value), request.post('/sys/login/getInfo')
        ])
        if (stopped) return
        roomName.value = room.name
        if (['CLOSED', 'ENDED'].includes(room.status)) {
          errorText.value = '会议已结束'
          return
        }
        if (room.isPrivate && String(identity.user.userId) !== room.hostId) {
          const answer = await ElMessageBox.prompt('请输入入会密码', room.name, { inputType: 'password' })
          password = answer.value
        }
        await getLocalMedia()
        if (stopped) return
        await initializeSocket()
        if (stopped) return
        window.addEventListener('beforeunload', handleBeforeUnload)
      } catch (error) {
        errorText.value = error.response?.data?.msg || '未能加入会议，请检查会议号或入会密码'
      }
    })

    onBeforeUnmount(() => {
      leaveRoom()
      window.removeEventListener('beforeunload', handleBeforeUnload)
    })

    const initializeSocket = async () => {
      const { data } = await admit(roomId.value, {
        password, audioEnabled: audioEnabled.value, videoEnabled: videoEnabled.value
      })
      if (stopped) { release(roomId.value).catch(() => {}); return }
      host.value = data.isHost
      localPeerId.value = data.peerId
      const ws = await connectRoom(roomId.value)
      if (stopped) { ws.close(); return }
      socket = ws
      ws.onopen = () => ws.send(JSON.stringify({ type: 'join', roomId: roomId.value }))
      ws.onmessage = e => handleSignalingMessage(JSON.parse(e.data)).catch(() => {
        if (!stopped && socket === ws) errorText.value = '连接对方媒体设备失败，仍可使用聊天'
      })
      ws.onclose = () => {
        if (socket !== ws || stopped) return
        connected.value = false
        Object.keys(rtcPeerConnections).forEach(removePeer)
        if (retryCount++ < 5) {
          retryTimer = setTimeout(() => initializeSocket().catch(() => { errorText.value = '重新连接失败，请重新加入' }), 900 * retryCount)
        } else errorText.value = '连接已中断，请重新加入'
      }
    }

    const endConference = async () => {
      await closeRoom(roomId.value)
      leaveRoom()
      router.replace('/conference/create')
    }

    // 处理信令消息
    const handleSignalingMessage = async (message) => {
      switch (message.type) {
        case 'room_created':
          localPeerId.value = message.peerId
          break
          
        case 'room_joined':
          localPeerId.value = message.peerId
          connected.value = true
          retryCount = 0
          break
        case 'kicked':
        case 'room_updated':
          if (message.type === 'kicked' || ['CLOSED', 'ENDED'].includes(message.status)) {
            leaveRoom()
            router.replace('/conference/create')
          }
          break
        case 'media_state_change': {
          const peer = peers.value.find(p => p.id === message.peerId)
          if (peer) peer[`${message.mediaType}Enabled`] = message.enabled
          break
        }
        case 'error':
          errorText.value = message.message
          break
          
        case 'new_peer':
          createPeerConnection(message.peerId, message.displayName, false)
          if (message.initiator) await sendOffer(message.peerId)
          break
          
        case 'peer_left':
          removePeer(message.peerId)
          break
          
        case 'offer':
          await handleOffer(message)
          break
          
        case 'answer':
          await handleAnswer(message)
          break
          
        case 'ice_candidate':
          handleIceCandidate(message)
          break
          
        case 'chat_message':
          handleChatMessage(message)
          break
      }
    }
    
    const getLocalMedia = async () => {
      try {
        localStream = await navigator.mediaDevices.getUserMedia({ audio: true, video: true })
        if (stopped) { localStream.getTracks().forEach(t => t.stop()); return }
      } catch {
        // Chat and receiving media work even when cameras or microphones are unavailable.
        localStream = new MediaStream()
        audioEnabled.value = videoEnabled.value = false
        errorText.value = '摄像头或麦克风不可用，已进入文字聊天模式'
      }
      peers.value.push({ id: 'local', displayName: '我', isLocal: true,
        audioEnabled: audioEnabled.value, videoEnabled: videoEnabled.value })
      await nextTick()
      if (videoRefs.local) videoRefs.local.srcObject = localStream
    }

    const createPeerConnection = (peerId, displayName) => {
      if (rtcPeerConnections[peerId]) return rtcPeerConnections[peerId]
      peers.value.push({id: peerId, displayName, audioEnabled: true, videoEnabled: true, isLocal: false})
      const stun = import.meta.env.VITE_RTC_STUN_URL
      const peerConnection = new RTCPeerConnection({ iceServers: stun ? [{ urls: stun }] : [] })
      if (!localStream.getTracks().length) {
        for (const kind of ['audio', 'video']) peerConnection.addTransceiver(kind, { direction: 'recvonly' })
      }
      // 添加本地流轨道到连接
      localStream.getTracks().forEach(track => {
        peerConnection.addTrack(track, localStream)
      })
      
      peerConnection.onicecandidate = ({ candidate }) => {
        if (candidate) signal(peerId, 'ice_candidate', { candidate })
      }
      peerConnection.ontrack = async event => {
        await nextTick()
        const player = videoRefs[peerId]
        if (player && event.streams[0]) player.srcObject = event.streams[0]
      }
      rtcPeerConnections[peerId] = peerConnection
      return peerConnection
    }

    const signal = (targetPeerId, type, payload) => {
      if (socket?.readyState === WebSocket.OPEN) {
        socket.send(JSON.stringify({ type, targetPeerId, roomId: roomId.value, ...payload }))
      }
    }
    const sendOffer = async peerId => {
      const pc = rtcPeerConnections[peerId]
      await pc.setLocalDescription(await pc.createOffer())
      signal(peerId, 'offer', { offer: pc.localDescription })
    }
    const handleOffer = async ({ peerId, displayName, offer }) => {
      const pc = createPeerConnection(peerId, displayName)
      await pc.setRemoteDescription(offer)
      await flushCandidates(peerId)
      await pc.setLocalDescription(await pc.createAnswer())
      signal(peerId, 'answer', { answer: pc.localDescription })
    }
    const handleAnswer = async ({ peerId, answer }) => {
      const pc = rtcPeerConnections[peerId]
      if (!pc) return
      await pc.setRemoteDescription(answer)
      await flushCandidates(peerId)
    }
    const flushCandidates = async peerId => {
      for (const candidate of pendingCandidates.get(peerId) || []) {
        await rtcPeerConnections[peerId]?.addIceCandidate(candidate)
      }
      pendingCandidates.delete(peerId)
    }
    const handleIceCandidate = ({ peerId, candidate }) => {
      if (rtcPeerConnections[peerId]?.remoteDescription) {
        return rtcPeerConnections[peerId].addIceCandidate(candidate).catch(() => { errorText.value = '无法连接对方媒体设备' })
      }
      if (!pendingCandidates.has(peerId)) pendingCandidates.set(peerId, [])
      pendingCandidates.get(peerId).push(candidate)
    }

    const removePeer = (peerId) => {
      pendingCandidates.delete(peerId)
      // 关闭并删除连接
      if (rtcPeerConnections[peerId]) {
        rtcPeerConnections[peerId].close()
        delete rtcPeerConnections[peerId]
      }
      
      // 从列表中移除
      delete videoRefs[peerId]
      peers.value = peers.value.filter(peer => peer.id !== peerId)
    }
    
    // 切换音频
    const toggleAudio = () => {
      if (localStream) {
        const audioTrack = localStream.getAudioTracks()[0]
        if (audioTrack) {
          audioTrack.enabled = !audioTrack.enabled
          audioEnabled.value = audioTrack.enabled
          
          if (socket?.readyState !== WebSocket.OPEN) return
          socket.send(JSON.stringify({
            type: 'media_state_change',
            mediaType: 'audio',
            enabled: audioTrack.enabled
          }))
        }
      }
    }
    
    // 切换视频
    const toggleVideo = () => {
      if (localStream) {
        const videoTrack = localStream.getVideoTracks()[0]
        if (videoTrack) {
          videoTrack.enabled = !videoTrack.enabled
          videoEnabled.value = videoTrack.enabled
          
          if (socket?.readyState !== WebSocket.OPEN) return
          socket.send(JSON.stringify({
            type: 'media_state_change',
            mediaType: 'video',
            enabled: videoTrack.enabled
          }))
        }
      }
    }
    
    // 切换屏幕共享
    const toggleScreenSharing = async () => {
      try {
        if (!isScreenSharing.value) {
          // 开始屏幕共享
          screenStream = await navigator.mediaDevices.getDisplayMedia({
            video: true
          })
          
          // 替换所有连接中的视频轨道
          const videoTrack = screenStream.getVideoTracks()[0]
          
          Object.values(rtcPeerConnections).forEach(pc => {
            const sender = pc.getSenders().find(s => s.track && s.track.kind === 'video')
            if (sender) {
              sender.replaceTrack(videoTrack)
            }
          })
          
          // 更新本地视频
          if (videoRefs['local']) {
            videoRefs['local'].srcObject = screenStream
          }
          
          // 监听屏幕共享结束事件
          videoTrack.onended = () => {
            stopScreenSharing()
          }
          
          isScreenSharing.value = true
        } else {
          // 停止屏幕共享
          stopScreenSharing()
        }
      } catch (error) {
        console.error('屏幕共享失败:', error)
        ElMessage.error('屏幕共享失败')
      }
    }
    
    // 停止屏幕共享
    const stopScreenSharing = () => {
      if (screenStream) {
        screenStream.getTracks().forEach(track => track.stop())
        screenStream = null
        
        // 恢复摄像头视频
        const videoTrack = localStream.getVideoTracks()[0]
        
        Object.values(rtcPeerConnections).forEach(pc => {
          const sender = pc.getSenders().find(s => s.track && s.track.kind === 'video')
          if (sender && videoTrack) {
            sender.replaceTrack(videoTrack)
          }
        })
        
        // 更新本地视频
        if (videoRefs['local']) {
          videoRefs['local'].srcObject = localStream
        }
        
        isScreenSharing.value = false
      }
    }
    
    // 发送聊天消息
    const sendChatMessage = () => {
      if (chatInput.value.trim() && socket?.readyState === WebSocket.OPEN) {
        const message = {
          type: 'chat_message',
          content: chatInput.value.trim(),
          roomId: roomId.value
        }
        
        socket.send(JSON.stringify(message))
        
        // 清空输入
        chatInput.value = ''
        
        // 滚动到底部
        scrollChatToBottom()
      }
    }
    
    // 处理聊天消息
    const handleChatMessage = (message) => {
      chatMessages.value.push({
        senderId: message.senderId,
        senderName: message.senderName,
        content: message.content,
        timestamp: new Date(message.timestamp)
      })
      
      // 滚动到底部
      scrollChatToBottom()
    }
    
    // 滚动聊天到底部
    const scrollChatToBottom = () => {
      if (chatMessagesContainer.value) {
        setTimeout(() => {
          if (chatMessagesContainer.value) chatMessagesContainer.value.scrollTop = chatMessagesContainer.value.scrollHeight
        }, 50)
      }
    }
    
    // 格式化时间
    const formatTime = (timestamp) => {
      const date = new Date(timestamp)
      return date.toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })
    }
    
    // 复制房间链接
    const copyRoomLink = () => {
      const link = `${window.location.origin}/#/conference/${roomId.value}`
      navigator.clipboard.writeText(link).then(() => {
        ElMessage.success('会议链接已复制到剪贴板')
      }).catch(err => {
        console.error('复制失败:', err)
        ElMessage.error('复制失败')
      })
    }
    
    // 离开会议
    const leaveConference = () => {
      ElMessageBox.confirm(
        '确定要离开会议吗？',
        '提示',
        {
          confirmButtonText: '确定',
          cancelButtonText: '取消',
          type: 'warning',
        }
      ).then(() => {
        leaveRoom()
        router.push('/conference/create')
      }).catch(() => {})
    }
    
    // 离开房间
    const leaveRoom = () => {
      if (stopped) return
      stopped = true
      clearTimeout(retryTimer)
      if (localPeerId.value && !connected.value) release(roomId.value).catch(() => {})
      connected.value = false
      // 通知服务器
      if (socket && socket.readyState === WebSocket.OPEN) {
        socket.send(JSON.stringify({
          type: 'leave',
          roomId: roomId.value
        }))
      }
      
      // 关闭所有连接
      Object.values(rtcPeerConnections).forEach(pc => pc.close())
      rtcPeerConnections = {}
      
      // 停止所有媒体流
      if (localStream) {
        localStream.getTracks().forEach(track => track.stop())
        localStream = null
      }
      
      if (screenStream) {
        screenStream.getTracks().forEach(track => track.stop())
        screenStream = null
      }
      
      // 关闭WebSocket连接
      if (socket) {
        socket.close()
        socket = null
      }
    }
    
    // 窗口关闭前处理
    const handleBeforeUnload = () => {
      leaveRoom()
    }
    
    return {
      can, host, connected, endConference, roomName, errorText, chatMessagesContainer,
      roomId,
      localPeerId,
      peers,
      videoRefs,
      audioEnabled,
      videoEnabled,
      isScreenSharing,
      chatMessages,
      chatInput,
      toggleAudio,
      toggleVideo,
      toggleScreenSharing,
      sendChatMessage,
      formatTime,
      copyRoomLink,
      leaveConference
    }
  }
}
</script>

<style scoped>
.video-conference-container { display:flex;flex-direction:column;min-height:560px;height:calc(100dvh - 68px);min-width:0 }
.conference-header,.room-title,.room-info { display:flex;gap:12px;align-items:center;flex-wrap:wrap;overflow-wrap:anywhere }
.conference-header { justify-content:space-between;padding-bottom:20px;border-bottom:1px solid var(--line) }
.room-title .connected { color:var(--el-color-success) }
.room-info .el-button { margin:0 }
.conference-main { display:flex;flex:1;overflow:hidden;min-width:0;padding:22px 0 }
.video-grid { flex:1;display:grid;min-width:0;grid-template-columns:repeat(auto-fit,minmax(min(260px,100%),1fr));grid-auto-rows:1fr;gap:14px;padding-right:22px;overflow:auto }
.video-container { position:relative;background:#18243b;border-radius:10px;min-height:170px;overflow:hidden }
.video-container video { width:100%;height:100%;object-fit:contain }
.placeholder { position:absolute;left:50%;top:50%;transform:translate(-50%,-50%);display:grid;place-items:center;width:72px;height:72px;border-radius:50%;color:#fff;font-size:25px;font-weight:600;background:var(--brand) }
.peer-info { position:absolute;bottom:12px;left:12px;max-width:calc(100% - 24px);gap:8px;border-radius:6px;overflow-wrap:anywhere;display:flex;align-items:center;padding:8px 12px;background:#142039cc;color:#fff }
.peer-status,.peer-controls { display:flex;gap:8px }
.conference-sidebar { width:clamp(290px,28vw,350px);min-width:0;display:flex;flex-direction:column;border-left:1px solid var(--line) }
.participants-list { padding:0 0 12px 22px;border-bottom:1px solid var(--line);max-height:35%;overflow:auto }
.participants-list h3,.chat-panel h3 { margin:0 0 10px }
.participants-list ul { list-style:none;padding:0;margin:0 }
.participants-list li { display:flex;justify-content:space-between;align-items:center;padding:8px 0;overflow-wrap:anywhere }
.participants-list li.is-local { font-weight:600;color:var(--brand) }
.chat-panel { flex:1;display:flex;flex-direction:column;min-height:0;padding:18px 0 0 22px }
.chat-messages { flex:1;overflow-y:auto;padding:10px 0 }
.chat-message { margin-bottom:10px;padding:10px 12px;border-radius:8px;background:var(--soft);max-width:88%;overflow-wrap:anywhere }
.chat-message.is-local { background:var(--tint);margin-left:auto }
.message-sender { font-weight:600;margin-bottom:5px }
.message-time { font-size:12px;color:var(--slate);text-align:right;margin-top:4px }
.chat-input { display:flex;gap:10px;margin-top:10px }
.conference-controls { display:flex;justify-content:center;gap:12px;padding-top:18px;background:white;border-top:1px solid var(--line) }
.conference-controls .el-button { height:42px;margin:0 }
.conference-controls .el-icon { font-size:17px }
@media(max-width:760px){
  .conference-header,.conference-main { flex-direction:column;gap:14px;align-items:stretch }
  .conference-sidebar { width:100%;border-left:0 }
  .video-grid { grid-template-columns:minmax(0,1fr);padding:0;max-height:55vh }
  .participants-list { max-height:180px;padding-left:0 }
  .chat-panel { padding-left:0 }
  .chat-messages { max-height:260px;min-height:90px }
  .conference-controls { position:sticky;bottom:0;padding:10px 0;gap:12px;z-index:4 }
  .conference-controls .el-button { width:46px;height:44px }
  .conference-controls .el-icon+span { display:none }
  .video-conference-container { height:auto }
}
</style>
