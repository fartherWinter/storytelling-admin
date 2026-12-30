<template>
  <main class="login">
    <section aria-labelledby="login-title">
      <div class="brand"><img src="/chronos.svg" alt="" width="32" height="32">Chronos</div>
      <h1 id="login-title">登录工作台</h1>
      <el-form :model="loginForm" :rules="rules" ref="loginFormRef" label-position="top" size="large"
        hide-required-asterisk @submit.prevent="handleLogin">
        <el-form-item label="用户名" prop="username">
          <el-input v-model.trim="loginForm.username" name="username" autocomplete="username" placeholder="请输入用户名" />
        </el-form-item>
        <el-form-item label="密码" prop="password">
          <el-input v-model="loginForm.password" type="password" name="password" autocomplete="current-password" show-password placeholder="请输入密码" />
        </el-form-item>
        <el-form-item label="验证码" prop="code">
          <div class="captcha">
            <el-input v-model.trim="loginForm.code" name="code" autocomplete="off" placeholder="请输入验证码" maxlength="6" />
            <button v-if="captchaImg" type="button" title="换一张" aria-label="换一张验证码"
              :disabled="loginLoading || captchaLoading" @click="getCaptcha">
              <img :src="captchaImg" class="captcha-image" alt="验证码" />
            </button>
            <el-button v-else :loading="captchaLoading" @click="getCaptcha">{{ captchaLoading ? '加载中' : '重新获取' }}</el-button>
          </div>
        </el-form-item>
        <el-button class="submit" type="primary" native-type="submit" :loading="loginLoading" :disabled="captchaLoading || !captchaImg">登录</el-button>
      </el-form>
    </section>
  </main>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import service from '@/utils/request'
import { setToken } from '@/utils/auth'

const router = useRouter()
const loginForm = ref({ username: '', password: '', code: '', uuid: '' })
const loginFormRef = ref(null)
const captchaImg = ref('')
const captchaLoading = ref(false)
const loginLoading = ref(false)
const rules = {
  username: [{ required: true, message: '请输入用户名', trigger: 'blur' }],
  password: [{ required: true, message: '请输入密码', trigger: 'blur' }],
  code: [{ required: true, message: '请输入验证码', trigger: 'blur' }]
}

function getCaptcha() {
  if (captchaLoading.value) return
  loginForm.value.code = ''
  loginForm.value.uuid = ''
  captchaImg.value = ''
  captchaLoading.value = true
  return service.post('/sys/login/captchaImage', {}, { responseType: 'json' }).then(res => {
    if (res.data) {
      captchaImg.value = 'data:image/jpeg;base64,' + res.data.img
      loginForm.value.uuid = res.data.uuid
    }
  }).catch(() => {
    captchaImg.value = ''
    loginForm.value.uuid = ''
  }).finally(() => {
    captchaLoading.value = false
  })
}
onMounted(() => {
  getCaptcha()
})

function handleLogin() {
  if (loginLoading.value || captchaLoading.value || !loginForm.value.uuid) return
  loginFormRef.value.validate(valid => {
    if (valid) {
      loginLoading.value = true
      service.post('/sys/login/login', {
        userName: loginForm.value.username,
        passWord: loginForm.value.password,
        code: loginForm.value.code,
        uuid: loginForm.value.uuid
      }).then(res => {
        if (String(res.code) === '200') {
          setToken(res.data.key)
          ElMessage.success('登录成功')
          router.push('/')
        } else {
          ElMessage.error(res.msg || '用户名、密码或验证码错误')
          getCaptcha()
        }
      }).catch(getCaptcha).finally(() => {
        loginLoading.value = false
      })
    }
  })
}
</script>

<style scoped>
.login { display:grid;place-items:center;min-height:100dvh;background:var(--soft);padding:32px 18px }
section { width:min(100%,452px);min-width:0;background:white;padding:40px 44px 46px;border:1px solid var(--line);border-radius:14px }
.brand { display:flex;align-items:center;gap:10px;font:700 24px 'Segoe UI',sans-serif;letter-spacing:-.6px }
h1 { font-size:24px;letter-spacing:-.5px;margin:34px 0 22px }
.el-form-item { margin-bottom:22px }
.el-form-item :deep(.el-form-item__label) { font-weight:550;line-height:1.45 }
.captcha { display:grid;grid-template-columns:minmax(0,1fr) 117px;gap:12px;width:100% }
.captcha button:not(.el-button) { cursor:pointer;border:1px solid var(--line);padding:0;background:white;border-radius:7px;overflow:hidden }
.captcha-image { display:block;object-fit:contain;width:100%;height:38px }
.submit { margin-top:8px;height:44px;width:100%;font-size:15px }
@media(max-width:520px) {
  .login { background:white;padding:36px 26px;align-items:start }
  section { padding:8vh 0 0;border:none }
  .captcha { grid-template-columns:minmax(0,1fr) 104px;gap:8px }
}
</style>
