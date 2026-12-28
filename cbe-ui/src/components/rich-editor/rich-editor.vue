<!-- 轻量富文本编辑器：用于公告内容等 HTML 内容编辑，不依赖外部编辑器 -->
<script lang="ts" setup>
import { ElMessageBox } from 'element-plus'

defineOptions({ name: 'RichEditor' })

const props = withDefaults(
  defineProps<{
    modelValue?: string
    placeholder?: string
    height?: string
  }>(),
  {
    placeholder: '请输入内容',
    height: '280px'
  }
)

const emit = defineEmits<{
  'update:modelValue': [value: string]
}>()

const editorRef = ref<HTMLDivElement>()

const content = computed({
  get: () => props.modelValue ?? '',
  set: (value: string) => emit('update:modelValue', value)
})

const isEmpty = computed(() => !content.value || content.value === '<br>')

const toolbarActions = [
  { name: '加粗', icon: 'lucide:bold', command: 'bold' },
  { name: '斜体', icon: 'lucide:italic', command: 'italic' },
  { name: '下划线', icon: 'lucide:underline', command: 'underline' },
  { name: '删除线', icon: 'lucide:strikethrough', command: 'strikeThrough' },
  { name: '无序列表', icon: 'lucide:list', command: 'insertUnorderedList' },
  { name: '有序列表', icon: 'lucide:list-ordered', command: 'insertOrderedList' },
  { name: '引用', icon: 'lucide:quote', command: 'formatBlock', value: 'blockquote' },
  { name: '清除格式', icon: 'lucide:eraser', command: 'removeFormat' }
]

/** 将编辑器当前 HTML 同步回 v-model */
function syncContent() {
  const editor = editorRef.value
  if (!editor) {
    return
  }
  const html = editor.innerHTML === '<br>' ? '' : editor.innerHTML
  content.value = html
}

/** 外部值变化时更新编辑器内容，避免输入过程中重置光标 */
function renderContent(value: string) {
  const editor = editorRef.value
  if (!editor) {
    return
  }
  if (editor.innerHTML !== value) {
    editor.innerHTML = value || ''
  }
}

watch(
  () => props.modelValue,
  (value) => renderContent(value || '')
)

onMounted(() => {
  renderContent(props.modelValue || '')
})

/** 执行富文本命令并同步内容 */
function runCommand(command: string, value?: string) {
  editorRef.value?.focus()
  document.execCommand(command, false, value)
  syncContent()
}

/** 插入链接 */
async function insertLink() {
  try {
    const { value } = await ElMessageBox.prompt('请输入链接地址', '插入链接', {
      inputValue: 'https://',
      inputPattern: /^https?:\/\/.+/,
      inputErrorMessage: '请输入以 http:// 或 https:// 开头的链接'
    })
    runCommand('createLink', value)
  } catch {
    // 取消输入，无需处理
  }
}
</script>

<template>
  <div class="rich-editor">
    <div class="rich-editor__toolbar">
      <ElTooltip v-for="action in toolbarActions" :key="action.name" :content="action.name">
        <ElButton text class="!h-30px !w-30px !p-0" @mousedown.prevent @click="runCommand(action.command, action.value)">
          <Icon :icon="action.icon" />
        </ElButton>
      </ElTooltip>
      <ElTooltip content="插入链接">
        <ElButton text class="!h-30px !w-30px !p-0" @mousedown.prevent @click="insertLink">
          <Icon icon="lucide:link" />
        </ElButton>
      </ElTooltip>
    </div>
    <div
      ref="editorRef"
      class="rich-editor__content"
      :class="{ 'is-empty': isEmpty }"
      :data-placeholder="placeholder"
      :style="{ minHeight: height }"
      contenteditable="true"
      role="textbox"
      aria-multiline="true"
      @input="syncContent"
      @blur="syncContent"
    ></div>
  </div>
</template>

<style scoped lang="scss">
.rich-editor {
  width: 100%;
  overflow: hidden;
  border: 1px solid var(--el-border-color);
  border-radius: var(--el-border-radius-base);
  background: var(--el-fill-color-blank);

  &__toolbar {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 2px;
    min-height: 40px;
    padding: 4px 8px;
    border-bottom: 1px solid var(--el-border-color-lighter);
    background: var(--el-fill-color-light);
  }

  &__content {
    position: relative;
    box-sizing: border-box;
    max-height: 50vh;
    padding: 8px 12px;
    overflow-y: auto;
    font-size: 14px;
    line-height: 1.6;
    color: var(--el-text-color-regular);
    outline: none;

    &.is-empty::before {
      position: absolute;
      color: var(--el-text-color-placeholder);
      pointer-events: none;
      content: attr(data-placeholder);
    }

    :deep(p) {
      margin: 0 0 6px;
    }

    :deep(img) {
      max-width: 100%;
    }

    :deep(ul),
    :deep(ol) {
      padding-left: 22px;
      margin: 0 0 6px;
    }

    :deep(blockquote) {
      padding-left: 10px;
      margin: 0 0 8px;
      color: var(--el-text-color-secondary);
      border-left: 3px solid var(--el-border-color);
    }

    :deep(a) {
      color: var(--el-color-primary);
    }
  }
}
</style>