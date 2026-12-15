<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { Decoration, EditorView, highlightActiveLine, highlightSpecialChars, lineNumbers, keymap } from '@codemirror/view'
import { defaultKeymap, history, historyKeymap, indentWithTab } from '@codemirror/commands'
import { bracketMatching, indentOnInput, indentUnit } from '@codemirror/language'
import { EditorState } from '@codemirror/state'
import { cpp } from '@codemirror/lang-cpp'
import { fontSize } from '../editorPreferences'
import { oneDark } from '@codemirror/theme-one-dark'

const props = defineProps<{ modelValue: string, readonly?: boolean, label: string, initialRange?: { startLine: number, endLine: number } }>()
const emit = defineEmits<{ 'update:modelValue': [text: string] }>()
const container = ref<HTMLDivElement>()
let editor: EditorView | undefined
onMounted(() => {
  const doc = EditorState.create({ doc: props.modelValue }).doc
  const range = props.initialRange
  const highlights = []
  if (props.readonly && range && range.startLine >= 1 && range.endLine <= doc.lines) {
    const mark = Decoration.line({ class: 'diagnostic-line' })
    for (let n = range.startLine; n <= range.endLine; n++) highlights.push(mark.range(doc.line(n).from))
  }
  editor = new EditorView({
    doc,
    extensions: [
      EditorView.decorations.of(Decoration.set(highlights)),
      lineNumbers(), highlightActiveLine(), highlightSpecialChars(), cpp(), oneDark,
      history(), bracketMatching(), indentOnInput(), indentUnit.of('    '),
      keymap.of([...defaultKeymap, ...historyKeymap, indentWithTab]),
      EditorState.readOnly.of(!!props.readonly),
      EditorView.editable.of(!props.readonly),
      EditorView.contentAttributes.of({ 'aria-label': props.label, ...(props.readonly ? { tabindex: '0' } : {}) }),
      EditorView.updateListener.of(update => {
        if (update.docChanged) emit('update:modelValue', update.state.doc.toString())
      }),
    ],
    parent: container.value,
  })
  if (highlights.length) editor.dispatch({ effects: EditorView.scrollIntoView(highlights[0].from, { y: 'center' }) })
})
watch(() => props.modelValue, text => {
  if (editor && text !== editor.state.doc.toString()) {
    editor.dispatch({ changes: { from: 0, to: editor.state.doc.length, insert: text } })
  }
})
watch(fontSize, () => editor?.requestMeasure(), { flush:'post' })
onBeforeUnmount(() => editor?.destroy())
</script>

<template><div ref="container" class="editor" :style="{ '--code-size':fontSize+'px' }" /></template>

<style scoped>
.editor { min-width:0; overflow:hidden; border-radius:10px }
.editor :deep(.cm-editor) { height:clamp(340px,52vh,670px); background:#102537 }
.editor :deep(.cm-gutters) { background:#102537; color:#8da6b8; padding:0 8px }
.editor :deep(.cm-scroller) { font:var(--code-size)/1.76 var(--mono); overflow:auto }
.editor :deep(.cm-activeLine) { background:#1b3649 }
.editor :deep(.cm-content) { padding:20px 0 }
.editor :deep(.cm-line) { padding-inline:14px }
.editor :deep(.cm-line.diagnostic-line) { background:#e5a11c33; box-shadow:inset 3px 0 #ffce64 }
.editor :deep(.cm-focused) { outline:2px solid #42baa9; outline-offset:-2px }
</style>
