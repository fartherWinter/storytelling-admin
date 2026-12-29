import request from '@/utils/request'

const base = '/workflow/approval'
const get = path => request.get(`${base}/${path}`).then(res => res.data)
const post = (path, body = {}) => request.post(`${base}/${path}`, body).then(res => res.data)

export const approval = {
  list: () => get('list'),
  detail: id => get(id),
  diagram: id => request.get(`${base}/${id}/diagram`, { responseType: 'blob' }).then(res => res.data),
  deploy: () => post('deploy'),
  start: form => post('start', form),
  decide: (task, approved, comment) => post(`task/${task}`, { approved, comment }),
  resubmit: (task, form) => post(`task/${task}/resubmit`, form),
  assign: (task, action, targetId, comment) => post(`task/${task}/${action}`, { targetId, comment }),
  pause: (id, suspended) => post(`${id}/${suspended ? 'resume' : 'suspend'}`)
}
