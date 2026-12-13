<script setup lang="ts">
import { teacher } from '../api'
import ProblemManager from './ProblemManager.vue'
import PracticeView from './PracticeView.vue'
</script>

<template>
  <ProblemManager v-if="teacher" />
  <PracticeView v-else />
</template>
