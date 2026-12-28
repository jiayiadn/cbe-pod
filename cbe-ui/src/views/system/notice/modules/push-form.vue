<script lang="ts" setup>
import { getSseConfig, type SseConfigRespVO } from '@/api/infra/sse'
import { pushNotice } from '@/api/system/notice'

defineOptions({ name: 'SystemNoticePushForm' })

type PushMode = 'WEBSOCKET' | 'SSE'

const PUSH_MODES: {
  value: PushMode
  label: string
  description: string
  docText: string
  docUrl: string
}[] = [
  {
    value: 'WEBSOCKET',
    label: 'WebSocket 推送',
    description: '全双工长连接，适合双向通信和在线交互，使用 ping/pong 保持连接。',
    docText: 'WebSocket 文档',
    docUrl: 'https://doc.iocoder.cn/websocket/'
  },
  {
    value: 'SSE',
    label: 'SSE 推送',
    description: '基于 HTTP 的服务端单向推送，适合通知类消息，EventSource 按 retry 自动重连。',
    docText: 'SSE 文档',
    docUrl: 'https://doc.iocoder.cn/sse/' // SSE 文档待发布，发布后确认路径
  }
] // 推送方式：每种协议各自的使用文档
const PUSH_MODE_KEY = 'cbe.push.mode' // 上次选择的推送方式

const message = useMessage()

const dialogVisible = ref(false)
const formLoading = ref(false) // 推送中
const noticeId = ref<number>() // 待推送的公告编号
const pushMode = ref<PushMode>('WEBSOCKET')
const sseConfig = ref<SseConfigRespVO>()

/** 当前环境是否开启对应推送方式 */
function isModeDisabled(mode: PushMode) {
  if (!sseConfig.value) {
    return false
  }
  return mode === 'SSE' ? !sseConfig.value.sseEnabled : !sseConfig.value.websocketEnabled
}

/** 选择推送方式 */
function selectMode(mode: PushMode) {
  if (!isModeDisabled(mode)) {
    pushMode.value = mode
  }
}

/** 打开弹窗 */
async function open(id: number) {
  noticeId.value = id
  // 默认选中上次的推送方式；该方式未开启、另一种已开启时，改为选中另一种
  const lastMode = localStorage.getItem(PUSH_MODE_KEY) === 'SSE' ? 'SSE' : 'WEBSOCKET'
  sseConfig.value = await getSseConfig()
  const enabled = { WEBSOCKET: !!sseConfig.value?.websocketEnabled, SSE: !!sseConfig.value?.sseEnabled }
  const otherMode = lastMode === 'SSE' ? 'WEBSOCKET' : 'SSE'
  pushMode.value = !enabled[lastMode] && enabled[otherMode] ? otherMode : lastMode
  dialogVisible.value = true
}

/** 确认推送 */
async function submitForm() {
  if (isModeDisabled(pushMode.value)) {
    message.warning('当前推送方式未开启')
    return
  }
  formLoading.value = true
  try {
    await pushNotice(noticeId.value!, pushMode.value)
    localStorage.setItem(PUSH_MODE_KEY, pushMode.value)
    dialogVisible.value = false
    message.success('推送成功')
  } finally {
    formLoading.value = false
  }
}

/** 供父组件打开表单弹窗 */
defineExpose({ open })
</script>

<template>
  <Dialog v-model="dialogVisible" title="选择推送方式" width="560">
    <div class="mb-12px text-13px text-[var(--el-text-color-secondary)]">
      推送方式只影响本次通知的接收通道，客户端需要已建立对应协议的连接。
    </div>
    <ElRadioGroup v-model="pushMode" class="w-full !block">
      <ElCard
        v-for="item in PUSH_MODES"
        :key="item.value"
        shadow="never"
        class="mb-12px"
        :class="{
          '!border-[var(--el-color-primary)]': pushMode === item.value,
          'cursor-pointer': !isModeDisabled(item.value),
          'cursor-not-allowed opacity-60': isModeDisabled(item.value)
        }"
        @click="selectMode(item.value)"
      >
        <div class="flex items-start justify-between gap-12px">
          <ElRadio :value="item.value" :disabled="isModeDisabled(item.value)" class="!h-auto !items-start">
            <div class="flex items-center gap-6px font-medium">
              {{ item.label }}
              <ElTag v-if="isModeDisabled(item.value)" size="small" type="info">未开启</ElTag>
            </div>
            <div class="mt-4px whitespace-normal text-12px text-[var(--el-text-color-secondary)]">
              {{ item.description }}
            </div>
          </ElRadio>
          <ElLink
            type="primary"
            :href="item.docUrl"
            target="_blank"
            class="shrink-0 !text-12px"
            @click.stop
          >
            {{ item.docText }}
          </ElLink>
        </div>
      </ElCard>
    </ElRadioGroup>
    <template #footer>
      <ElButton @click="dialogVisible = false">取 消</ElButton>
      <ElButton type="primary" :loading="formLoading" @click="submitForm">确认推送</ElButton>
    </template>
  </Dialog>
</template>
