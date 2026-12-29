<template>
  <el-result icon="warning" title="无访问权限" sub-title="请从菜单选择当前账户可访问的功能。">
    <template #extra>
      <el-button type="primary" @click="$router.push('/')">返回首页</el-button>
    </template>
  </el-result>
</template>
