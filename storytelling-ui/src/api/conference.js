import request from '@/utils/request'

const rooms = '/conference/rooms'
const path = id => `${rooms}/${encodeURIComponent(id)}`
export const listRooms = (params = {}) => request.get(`${rooms}/recent`, { params })
export const createRoom = data => request.post(rooms, data)
export const getRoom = id => request.get(path(id))
export const joinRoom = (id, data) => request.post(`${path(id)}/join`, data)
export const leaveRoom = id => request.post(`${path(id)}/leave`)
export const closeRoom = id => request.delete(path(id))
export const removeMember = (id, userId) => request.delete(`${path(id)}/participants/${userId}`)
export const listMembers = id => request.get(`${path(id)}/participants`)
export const changeRoom = (id, operation) => request.put(path(id), { operation })

export async function connectRoom(id) {
  const { data } = await request.post(`${path(id)}/ticket`)
  const url = new URL(`${request.defaults.baseURL}/conference/ws/${encodeURIComponent(id)}`, location.origin)
  url.protocol = url.protocol === 'https:' ? 'wss:' : 'ws:'
  url.searchParams.set('ticket', data.ticket)
  return new WebSocket(url)
}
