import {createRouter, createWebHashHistory} from 'vue-router'
import { getToken, removeToken } from '@/utils/auth'
import { can, setPermissions } from '@/utils/permission'
import request from '@/utils/request'

// 布局组件
import Layout from '@/layout/index.vue'

// 导入会议路由
import conferenceRoutes from './conference'

// 路由配置
// Each domain supplies its own page definitions. Unknown server menu paths never become routes.
export const businessPages = Object.values(import.meta.glob('../views/*/routes.ts', {eager:true,import:'default'})).flat()
const routes = [
    {path:'/business',component:Layout,children:businessPages.map(({path,title,component})=>({path,component,meta:{title}}))},
    {
        path: '/login',
        name: 'ErpLogin',
        component: () => import('@/views/ErpLogin.vue'),
        meta: {title: '登录', hidden: true}
    },
    {
        path: '/',
        component: Layout,
        redirect: '/dashboard/index',
        name: 'Dashboard',
        meta: {title: '仪表盘', icon: 'dashboard'},
        children: [
            {
                path: 'forbidden',
                name: 'Forbidden',
                component: () => import('@/layout/components/AccessDenied.vue'),
                meta: { title: '无访问权限', hidden: true }
            },
            {
                path: 'dashboard/index',
                name: 'DashboardIndex',
                component: () => import('@/views/dashboard/index.vue'),
                meta: {title: '我的工作台', icon: 'home'}
            },
            {
                path: 'dashboard/data-visualization',
                name: 'DataVisualization',
                component: () => import('@/views/dashboard/DataVisualization.vue'),
                meta: {title: '数据可视化', icon: 'chart'}
            },
            {
                path: 'dashboard/enhanced',
                name: 'EnhancedDashboard',
                component: () => import('@/views/dashboard/EnhancedDashboard.vue'),
                meta: {title: '增强型仪表盘', icon: 'dashboard'}
            }
        ]
    },

    // 工作流管理路由
    {
        path: '/workflow',
        component: Layout,
        redirect: '/workflow/admin',
        name: 'Workflow',
        meta: {title: '工作流管理', icon: 'workflow'},
        children: [
            { path: 'transfers', name: 'TransferInbox', component: () => import('@/views/workflow/TransferInbox.vue'), meta: {title:'调拨审核'} },
            {
                path: 'admin',
                name: 'AdminWorkflow',
                component: () => import('@/views/workflow/AdminWorkflow.vue'),
                meta: {title: '管理员创建流程', icon: 'user'}
            },

            {
                path: 'monitor',
                name: 'WorkflowMonitor',
                component: () => import('@/views/workflow/WorkflowMonitor.vue'),
                meta: {title: '流程监控', icon: 'Monitor'}
            },
            {
                path: 'config',
                name: 'WorkflowConfig',
                component: () => import('@/views/workflow/WorkflowConfig.vue'),
                meta: {title: '工作流配置', icon: 'Setting'}
            },
            {
                path: 'designer',
                name: 'SimplifiedProcessDesigner',
                component: () => import('@/views/workflow/SimplifiedProcessDesigner.vue'),
                meta: {title: '简化流程设计器', icon: 'Edit'}
            },
            {
                path: 'tasks',
                name: 'TaskManagement',
                component: () => import('@/views/workflow/TaskManagement.vue'),
                meta: {title: '任务管理', icon: 'List'}
            },
            {
                path: 'workflow-analytics',
                name: 'WorkflowAnalytics',
                component: () => import('@/views/workflow/WorkflowAnalytics.vue'),
                meta: {title: '工作流分析', icon: 'data-analysis'}
            },
            {
                path: 'form-designer',
                name: 'FormDesigner',
                component: () => import('@/views/workflow/FormDesigner.vue'),
                meta: {title: '表单设计器', icon: 'edit'}
            },
            {
                path: 'process-designer-simple',
                name: 'ProcessDesignerSimple',
                component: () => import('@/views/ProcessDesignerDemo.vue'),
                meta: {title: '简化流程设计器', icon: 'edit'}
            }
        ]
    },

    // 供应链协同平台路由
    {
        path: '/supply-chain',
        component: Layout,
        redirect: '/supply-chain/index',
        name: 'SupplyChain',
        meta: {title: '供应链协同', icon: 'link'},
        children: [
            {
                path: 'index',
                name: 'SupplyChainIndex',
                component: () => import('@/views/supplyChain/index.vue'),
                meta: {title: '供应链概览', icon: 'dashboard'}
            },
            {
                path: 'partners',
                name: 'SupplyChainPartners',
                component: () => import('@/views/supplyChain/Partners.vue'),
                meta: {title: '合作伙伴管理', icon: 'partners'}
            },
            {
                path: 'inventory',
                name: 'SupplyChainInventory',
                component: () => import('@/views/supplyChain/Inventory.vue'),
                meta: {title: '库存管理', icon: 'inventory'}
            },
            {
                path: 'logistics',
                name: 'SupplyChainLogistics',
                component: () => import('@/views/supplyChain/Logistics.vue'),
                meta: {title: '物流追踪', icon: 'truck'}
            }
        ]
    },

    // ERP管理路由
    {
        path: '/erp',
        component: Layout,
        redirect: '/erp/customer',
        name: 'ERP',
        meta: {title: 'ERP管理', icon: 'Box'},
        children: [
            { path: 'planning', name: 'Planning', component: () => import('@/views/erp/Chronos.vue'), meta: {title:'补货中心'} },
            { path: 'chronos', name: 'Chronos', component: () => import('@/views/erp/Chronos.vue'), meta: {title:'经营时间机'} },
            {
                path: 'customer',
                name: 'CustomerManagement',
                component: () => import('@/views/erp/CustomerManagement.vue'),
                meta: {title: '客户管理', icon: 'User'}
            },
            {
                path: 'product',
                name: 'ProductManagement',
                component: () => import('@/views/erp/ProductManagement.vue'),
                meta: {title: '产品管理', icon: 'Goods'}
            },
            {
                path: 'inventory',
                name: 'InventoryManagement',
                component: () => import('@/views/erp/InventoryManagement.vue'),
                meta: {title: '库存管理', icon: 'Box'}
            },
            {
                path: 'supplier',
                name: 'SupplierManagement',
                component: () => import('@/views/erp/SupplierManagement.vue'),
                meta: {title: '供应商管理', icon: 'OfficeBuilding'}
            }
        ]
    },

    {
        path: '/trade', component: Layout, redirect: '/trade/purchases',
        children: [
            { path: 'purchases', component: () => import('@/views/trade/Purchases.vue'), meta: {title: '采购管理'} },
            { path: 'sales', component: () => import('@/views/trade/Sales.vue'), meta: {title: '销售管理'} },
            { path: 'settlements', component: () => import('@/views/trade/Settlements.vue'), meta: {title: '往来对账'} }
        ]
    },
    {
        path: '/mall', component: Layout, redirect: '/mall/operations',
        children: [
            { path: 'operations', component: () => import('@/views/mall/Operations.vue'), meta: {title: '商城运营'} }
        ]
    },
    // 报表中心
    {
        path: '/report',
        component: Layout,
        redirect: '/report/center',
        name: 'Report',
        meta: {title: '报表中心', icon: 'document'},
        children: [
            {
                path: 'center',
                name: 'ReportCenter',
                component: () => import('@/views/report/ReportCenter.vue'),
                meta: {title: '报表管理', icon: 'folder'}
            },
            {
                path: 'designer',
                name: 'ReportDesigner',
                component: () => import('@/views/report/ReportDesigner.vue'),
                meta: {title: '报表设计', icon: 'edit'}
            },
            {
                path: 'preview',
                name: 'ReportPreview',
                component: () => import('@/views/report/ReportPreview.vue'),
                meta: {title: '报表预览', icon: 'view'}
            }
        ]
    },

    // 系统设置
    {
        path: '/system',
        component: Layout,
        redirect: '/system/settings',
        name: 'System',
        meta: {title: '系统设置', icon: 'setting'},
        children: [
            {
                path: 'settings',
                name: 'SystemSettings',
                component: () => import('@/views/system/Settings.vue'),
                meta: {title: '基础设置', icon: 'setting'}
            },
            {
                path: 'users',
                name: 'UserManagement',
                component: () => import('@/views/system/UserManagement.vue'),
                meta: {title: '用户管理', icon: 'user'}
            },
            {
                path: 'roles',
                name: 'RoleManagement',
                component: () => import('@/views/system/RoleManagement.vue'),
                meta: {title: '角色管理', icon: 'peoples'}
            }
        ]
    },

    // 添加会议路由
    ...conferenceRoutes,

    // 404页面必须放在最后
    {path: '/:pathMatch(.*)*', redirect: '/', meta: { hidden: true }}
]

const router = createRouter({
    history: createWebHashHistory(),
    routes
})

export const access = {
    ...Object.fromEntries(businessPages.map(page=>[page.path,[page.permission]])),
    '/erp/planning': ['erp:inventory:list'],
    '/trade/purchases': ['erp:purchase:list'],
    '/trade/sales': ['erp:sales:list'],
    '/trade/settlements': ['erp:settlement:list'],
    '/mall/operations': ['mall:operations:view'],
    '/erp/chronos': ['erp:inventory:list'],
    '/workflow/transfers': ['workflow:transfer:review'],
    '/erp/customer': ['erp:customer:list'],
    '/erp/product': ['erp:product:list'],
    '/erp/supplier': ['erp:supplier:list'],
    '/erp/inventory': ['erp:inventory:list'],
    '/system/users': ['system:user:list'],
    '/system/roles': ['system:role:list'],
    '/conference/create': ['conference:room:view', 'conference:room:create', 'conference:room:join'],
    '/workflow/admin': ['workflow:approval:use'],
    '/report/center': ['report:center:view']
}

router.beforeEach(async to => {
    const token = getToken()
    if (!token) {
        setPermissions([])
        return to.path === '/login' || '/login'
    }
    if (to.path === '/login') return '/'
    if (import.meta.env.VITE_FULL_STACK !== 'true') {
        if (businessPages.some(p=>p.path===to.path) || /^\/(mall|trade)\/|^\/erp\/planning/.test(to.path)) return '/forbidden'
        return true
    }
    try {
        const { data } = await request.post('/sys/login/getInfo')
        setPermissions(data.permission)
        to.meta.displayName = data.user.nickName || data.user.userName
        to.meta.grants = [...data.permission].sort().join()
        to.meta.roles = data.roles
        to.meta.userId = data.user.userId
    } catch {
        setPermissions([])
        removeToken()
        return '/login'
    }
    if (to.path === '/forbidden') return true
    if (to.path === '/dashboard/index') return true
    const required = to.name === 'VideoConference' ? ['conference:room:join'] : access[to.path]
    return required?.some(can) || '/forbidden'
})

router.afterEach(to => { document.title = `${to.meta.title || '经营管理'} · Chronos` })

export default router
