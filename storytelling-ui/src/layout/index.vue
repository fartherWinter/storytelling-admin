<template>
  <div class="app-wrapper">
    <!-- 侧边栏 -->
    <div class="sidebar-container" :class="{ 'is-collapse': isCollapse }">
      <router-link class="logo-container" to="/dashboard/index" aria-label="我的工作台">
        <span class="brand" aria-hidden="true">C</span>
        <h1 v-if="!isCollapse" class="logo-title">Chronos</h1>
      </router-link>
      <el-scrollbar>
        <el-menu
          :default-active="activeMenu"
          background-color="#122c43"
          text-color="#c5d6e4"
          active-text-color="#74e1ce"
          :collapse="isCollapse"
          :unique-opened="false"
          :collapse-transition="false"
          mode="vertical"
          router
        >
          <sidebar-item 
            v-for="route in routes" 
            :key="route.path" 
            :item="route" 
            :base-path="route.path" 
          />
        </el-menu>
      </el-scrollbar>
    </div>
    
    <!-- 主区域 -->
    <div class="main-container">
      <!-- 顶部导航栏 -->
      <div class="navbar">
        <div class="left-menu">
          <button class="hamburger-container" :aria-label="isCollapse ? '展开菜单' : '收起菜单'" @click="toggleSideBar">
            <el-icon><Expand v-if="isCollapse" /><Fold v-else /></el-icon>
          </button>
          <breadcrumb />
        </div>
        <div class="right-menu">
          <el-dropdown trigger="click">
            <div class="avatar-wrapper">
              <el-icon><UserFilled /></el-icon>
              <span class="user-name">{{ userName }}</span>
              <i class="el-icon-caret-bottom"></i>
            </div>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item @click="logout">退出登录</el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
      </div>
      
      <!-- 主内容区 -->
      <app-main />
    </div>
  </div>
</template>

<script setup>
import {setPermissions} from '@/utils/permission'
import { ref, computed, onMounted, onUnmounted, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { removeToken } from '@/utils/auth'
import { ElMessageBox, ElMessage } from 'element-plus'
import request from '@/utils/request'
import SidebarItem from './components/SidebarItem.vue'
import Breadcrumb from './components/Breadcrumb.vue'
import AppMain from './components/AppMain.vue'
import { Expand, Fold, UserFilled } from '@element-plus/icons-vue'

// 路由信息
const route = useRoute()
const router = useRouter()

// 侧边栏折叠状态
const smallScreen = window.matchMedia('(max-width: 600px)')
const isCollapse = ref(smallScreen.matches)
watch(() => route.path, () => { if (smallScreen.matches) isCollapse.value = true })
const adaptMenu = event => { isCollapse.value = event.matches }
smallScreen.addEventListener('change', adaptMenu)
onUnmounted(() => smallScreen.removeEventListener('change', adaptMenu))

// 菜单数据
const menuList = ref([])
const loading = ref(false)

// 切换侧边栏折叠状态
const toggleSideBar = () => {
  isCollapse.value = !isCollapse.value
}

// 当前激活的菜单
const activeMenu = computed(() => {
  const { meta, path } = route
  if (meta.activeMenu) {
    return meta.activeMenu
  }
  return path
})

// 获取菜单列表
const getMenuList = async () => {
  try {
    loading.value = true
    if (route.meta.displayName) {
      userName.value = route.meta.displayName
    } else {
      const { data } = await request.post('/sys/login/getInfo', {})
      setPermissions(data.permission)
      userName.value = data.user.nickName || data.user.userName
    }
    const response = await request({
      url: '/sys/login/getRouters',
      method: 'post',
      data: {}
    })
    
    if (String(response.code) === '200') {
      menuList.value = response.data || []
    } else {
      ElMessage.error(response.msg || '获取菜单失败')
    }
  } catch (error) {
    console.error('获取菜单失败:', error)
    ElMessage.error('获取菜单失败')
  } finally {
    loading.value = false
  }
}

// Use the server's route tree for navigation; view components stay locally registered.
const routes = computed(() => menuList.value.filter(menu => !menu.hidden))

// 用户信息
const userName = ref('')
const loggingOut = ref(false)

// 退出登录
const logout = async () => {
  if (loggingOut.value) return
  try {
    await ElMessageBox.confirm('确定要退出登录吗？', '提示', {
      confirmButtonText: '确定',
      cancelButtonText: '取消',
      type: 'warning'
    })
    loggingOut.value = true
    await request.post('/sys/login/logout')
    removeToken()
    setPermissions([])
    await router.push('/login')
  } catch (error) {
    if (error !== 'cancel' && error !== 'close') ElMessage.error('退出失败，请重试')
  } finally {
    loggingOut.value = false
  }
}

// 组件挂载时获取菜单
onMounted(() => {
  getMenuList()
})
</script>

<style scoped>
.app-wrapper {
  display: flex;
  height: 100vh;
  width: 100%;
}

.sidebar-container {
  width: 210px;
  flex-shrink: 0;
  height: 100%;
  background-color: #122c43;
  transition: width 0.28s;
  overflow: hidden;
}

.sidebar-container.is-collapse {
  width: 64px;
}

.logo-container {
  text-decoration: none;
  height: 60px;
  display: flex;
  align-items: center;
  justify-content: center;
  background-color: #0d2438;
  gap: 10px;
  padding: 0 16px;
}

.brand { font:700 21px/29px Georgia,serif; text-align:center; color:#91f5da; width:32px; height:32px; border:2px solid #53c2b0; border-radius:50% }
.sidebar-container :deep(.el-menu) { border-right:0 }
.sidebar-container :deep(.el-menu-item.is-active) { background:#1b4555; box-shadow:inset 3px 0 #69d9c2 }
.sidebar-container :deep(.el-scrollbar) { height:calc(100% - 60px) }

.logo-title {
  color: #fff;
  font-size: 18px;
  font-weight: bold;
  white-space: nowrap;
  overflow: hidden;
}

.main-container {
  flex: 1;
  background:#f3f6f9;
  min-width: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.navbar {
  height: 60px;
  flex-shrink: 0;
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 16px;
  box-shadow: 0 1px 4px rgba(0, 21, 41, 0.08);
  background-color: #fff;
}

.left-menu {
  display: flex;
  align-items: center;
  min-width: 0;
  overflow: hidden;
}

.hamburger-container {
  padding: 0 16px;
  cursor: pointer;
  font-size: 20px;
  border: 0;
  background: transparent;
  color: inherit;
  flex-shrink: 0;
}

.right-menu {
  display: flex;
  align-items: center;
}

.avatar-wrapper {
  display: flex;
  align-items: center;
  cursor: pointer;
}

.user-avatar {
  width: 30px;
  height: 30px;
  border-radius: 50%;
  margin-right: 8px;
}

.user-name {
  margin-right: 8px;
  font-size: 14px;
  max-width: 180px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

@media (max-width: 600px) {
  .sidebar-container {
    position: fixed;
    top: 60px;
    left: 0;
    height: calc(100vh - 60px);
    z-index: 100;
  }

  .sidebar-container.is-collapse { width: 0; visibility: hidden; }

  .navbar {
    padding: 0 8px;
  }

  .user-name {
    max-width: 90px;
  }

  .logo-title {
    font-size: 14px;
  }

  .logo-container {
    padding: 0 4px;
  }

  .hamburger-container {
    padding: 0 8px;
  }

  .left-menu :deep(.el-breadcrumb__item:not(:last-child)) {
    display: none;
  }
}
</style>
