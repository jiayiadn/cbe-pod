<!-- 全局通知公告推送监听：登录后在任意页面接收 notice-push 实时消息 -->
<script lang="ts" setup>
import { ElNotification } from 'element-plus'
import { useWebSocket } from '@vueuse/core'

import { getRefreshToken } from '@/utils/auth'

defineOptions({ name: 'LayoutNoticePush' })

interface NoticePushContent {
  id?: number
  title?: string
  content?: string
}

const refreshToken = getRefreshToken() // 使用 refreshToken：WebSocket 无法方便的刷新访问令牌
const wsUrl = refreshToken
  ? (import.meta.env.VITE_BASE_URL + '/infra/ws').replace(/^http/, 'ws') +
    '?token=' +
    encodeURIComponent(refreshToken)
  : ''

const { data, close } = useWebSocket(wsUrl, {
  immediate: !!refreshToken,
  autoConnect: !!refreshToken,
  autoReconnect: true,
  heartbeat: true
})

/** 将公告富文本内容转成纯文本用于通知展示 */
function toPlainText(html?: string) {
  if (!html) {
    return ''
  }
  const doc = new DOMParser().parseFromString(html, 'text/html')
  return (doc.body.textContent || '').replace(/\s+/g, ' ').trim()
}

/** 处理 notice-push 消息帧 */
function handleNoticePush(raw: string) {
  let frame: any
  try {
    frame = JSON.parse(raw)
  } catch {
    return
  }
  if (frame?.type !== 'notice-push') {
    return
  }
  let notice: NoticePushContent = {}
  try {
    notice = typeof frame.content === 'string' ? JSON.parse(frame.content) : frame.content || {}
  } catch {
    return
  }
  const title = notice.title || '系统通知'
  const content = toPlainText(notice.content)
  ElNotification({
    title: `通知公告：${title}`,
    message: content || '您收到一条新的通知公告',
    type: 'info',
    duration: 10000,
    position: 'top-right'
  })
}

watch(data, (value) => {
  if (!value || value === 'pong' || typeof value !== 'string') {
    return
  }
  handleNoticePush(value)
})

onBeforeUnmount(() => {
  close()
})
</script>

<template>
  <span class="hidden" />
</template>