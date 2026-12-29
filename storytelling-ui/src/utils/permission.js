import { ref } from 'vue'

const grants = ref(new Set())
export function setPermissions(values) {
  grants.value = new Set(values || [])
}
export function can(permission) {
  return grants.value.has('*:*:*') || grants.value.has(permission)
}
