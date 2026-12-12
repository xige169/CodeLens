<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { EditorView, highlightActiveLine, highlightSpecialChars, lineNumbers, keymap } from '@codemirror/view'
import { defaultKeymap, history, historyKeymap, indentWithTab } from '@codemirror/commands'
import { bracketMatching, indentOnInput, indentUnit } from '@codemirror/language'
import { EditorState } from '@codemirror/state'
import { cpp } from '@codemirror/lang-cpp'
import { oneDark } from '@codemirror/theme-one-dark'

const props = defineProps<{ modelValue: string, readonly?: boolean, label: string }>()
const emit = defineEmits<{ 'update:modelValue': [text: string] }>()
const container = ref<HTMLDivElement>()
let editor: EditorView | undefined
onMounted(() => {
  editor = new EditorView({
    doc: props.modelValue,
    extensions: [
      lineNumbers(), highlightActiveLine(), highlightSpecialChars(), cpp(), oneDark,
      history(), bracketMatching(), indentOnInput(), indentUnit.of('    '),
      keymap.of([...defaultKeymap, ...historyKeymap, indentWithTab]),
      EditorState.readOnly.of(!!props.readonly),
      EditorView.editable.of(!props.readonly),
      EditorView.contentAttributes.of({ 'aria-label': props.label }),
      EditorView.updateListener.of(update => {
        if (update.docChanged) emit('update:modelValue', update.state.doc.toString())
      }),
    ],
    parent: container.value,
  })
})
watch(() => props.modelValue, text => {
  if (editor && text !== editor.state.doc.toString()) {
    editor.dispatch({ changes: { from: 0, to: editor.state.doc.length, insert: text } })
  }
})
onBeforeUnmount(() => editor?.destroy())
</script>

<template><div ref="container" class="editor" /></template>

<style scoped>
.editor { min-width:0; overflow:hidden; border-radius:10px }
.editor :deep(.cm-editor) { height:clamp(340px,52vh,670px); background:#182339 }
.editor :deep(.cm-gutters) { background:#182339; color:#8a99b7; padding:0 8px }
.editor :deep(.cm-scroller) { font:14px/1.85 var(--mono); overflow:auto }
.editor :deep(.cm-content) { padding:18px 0 }
.editor :deep(.cm-focused) { outline:2px solid #577eff; outline-offset:-2px }
</style>
