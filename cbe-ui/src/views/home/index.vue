<!-- 首页（精简版） -->
<script lang="ts" setup>
import { useUserStore } from '@/store/modules/user'

defineOptions({ name: 'Index' })

const router = useRouter()
const userStore = useUserStore()

const displayName = computed(() => userStore.getUser.nickname || '管理员')
const avatar = computed(() => userStore.getUser.avatar)
const today = new Intl.DateTimeFormat('zh-CN', {
  year: 'numeric',
  month: 'long',
  day: 'numeric',
  weekday: 'long'
}).format(new Date())

interface Shortcut {
  name: string
  desc: string
  path: string
  icon: string
  color: string
}

const shortcuts: Shortcut[] = [
  { name: '用户管理', desc: '系统用户与账号状态', path: '/system/user', icon: 'ep:user', color: '#409eff' },
  { name: '角色管理', desc: '角色与数据权限分配', path: '/system/role', icon: 'ep:lock', color: '#67c23a' },
  { name: '菜单管理', desc: '菜单、按钮与权限标识', path: '/system/menu', icon: 'ep:menu', color: '#e6a23c' },
  { name: '部门管理', desc: '组织架构与部门归属', path: '/system/dept', icon: 'ep:office-building', color: '#909399' },
  { name: '参数配置', desc: '系统参数与开关配置', path: '/infra/config', icon: 'ep:setting', color: '#409eff' },
  { name: '定时任务', desc: '调度任务与执行日志', path: '/infra/job', icon: 'ep:timer', color: '#f56c6c' },
  { name: '文件配置', desc: '文件存储通道配置', path: '/infra/file-config', icon: 'ep:files', color: '#13c2c2' }
]

const modules = [
  {
    name: '系统管理',
    icon: 'ep:setting',
    color: '#409eff',
    items: ['用户管理', '角色管理', '菜单管理', '部门管理', '岗位管理', '字典管理', '租户管理', '日志管理']
  },
  {
    name: '基础设施',
    icon: 'ep:tools',
    color: '#67c23a',
    items: ['参数配置', '定时任务', '文件配置', 'API 日志', 'Redis 监控', 'WebSocket', 'SSE']
  }
]

function go(path: string) {
  router.push(path)
}
</script>

<template>
  <div>
    <ElCard shadow="never">
      <div class="flex flex-wrap items-center justify-between">
        <div class="flex items-center">
          <ElAvatar :src="avatar" :size="64" class="mr-16px">
            <img src="@/assets/common/avatar.gif" alt="" />
          </ElAvatar>
          <div>
            <div class="text-20px font-bold">欢迎回来，{{ displayName }}</div>
            <div class="mt-8px text-14px text-gray-500">{{ today }} · CBE 管理系统</div>
          </div>
        </div>
        <ElTag type="success" effect="plain">CBE·SOP</ElTag>
      </div>
    </ElCard>

    <ElCard shadow="never" class="mt-8px">
      <template #header>
        <span>快捷入口</span>
      </template>
      <ElRow :gutter="16">
        <ElCol
          v-for="item in shortcuts"
          :key="item.path"
          :xs="24"
          :sm="12"
          :md="8"
          :lg="6"
          class="mb-16px"
        >
          <div class="shortcut-item" @click="go(item.path)">
            <Icon
              :icon="item.icon"
              :size="28"
              :style="{ color: item.color }"
              class="mr-12px flex-none"
            />
            <div class="min-w-0">
              <div class="text-14px font-bold">{{ item.name }}</div>
              <div class="mt-4px truncate text-12px text-gray-400">{{ item.desc }}</div>
            </div>
          </div>
        </ElCol>
      </ElRow>
    </ElCard>

    <ElRow :gutter="16" class="mt-8px">
      <ElCol v-for="m in modules" :key="m.name" :xs="24" :md="12" class="mb-8px">
        <ElCard shadow="never" class="h-full">
          <template #header>
            <div class="flex items-center">
              <Icon :icon="m.icon" :size="20" :style="{ color: m.color }" class="mr-8px" />
              <span>{{ m.name }}</span>
            </div>
          </template>
          <div class="flex flex-wrap gap-8px">
            <ElTag v-for="item in m.items" :key="item" type="info" effect="plain">
              {{ item }}
            </ElTag>
          </div>
        </ElCard>
      </ElCol>
    </ElRow>
  </div>
</template>

<style lang="scss" scoped>
.shortcut-item {
  display: flex;
  align-items: center;
  padding: 12px;
  cursor: pointer;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 6px;
  transition:
    border-color 0.2s,
    box-shadow 0.2s;

  &:hover {
    border-color: var(--el-color-primary);
    box-shadow: 0 2px 8px rgb(0 0 0 / 8%);
  }
}
</style>
