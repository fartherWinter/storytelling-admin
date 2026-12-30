import { onBeforeUnmount, ref } from 'vue'
import './directory.css'

export function useCompactDirectory() {
  const media = window.matchMedia('(max-width: 1030px)')
  const compact = ref(media.matches)
  const update = () => { compact.value = media.matches }
  media.addEventListener('change', update)
  onBeforeUnmount(() => media.removeEventListener('change', update))
  return compact
}
