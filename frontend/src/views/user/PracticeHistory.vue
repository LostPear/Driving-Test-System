<template>
  <div class="max-w-4xl mx-auto space-y-6">
    <div class="card">
      <div class="flex items-center justify-between">
        <h1 class="text-2xl font-bold text-gray-900">练习记录</h1>
        <button class="btn-secondary" @click="$router.push('/user/practice')">返回练习</button>
      </div>
    </div>

    <div class="card">
      <h2 class="text-xl font-bold text-gray-900 mb-4">历史练习记录</h2>
      <div v-if="practiceHistory.length > 0" class="space-y-3">
        <div
          v-for="record in practiceHistory"
          :key="record.id"
          class="flex items-center justify-between p-4 border border-gray-200 rounded-lg hover:bg-gray-50 cursor-pointer"
          @click="viewResult(record.id)"
        >
          <div class="flex items-center space-x-4">
            <div class="h-12 w-12 rounded-lg flex items-center justify-center bg-blue-100">
              <svg class="h-6 w-6 text-blue-600" fill="none" stroke="currentColor" viewBox="0 0 24 24">
                <path stroke-linecap="round" stroke-linejoin="round" stroke-width="2" d="M9 12h6m-6 4h6m2 5H7a2 2 0 01-2-2V5a2 2 0 012-2h5.586a1 1 0 01.707.293l5.414 5.414a1 1 0 01.293.707V19a2 2 0 01-2 2z" />
              </svg>
            </div>
            <div>
              <h3 class="font-medium text-gray-900">{{ record.title }}</h3>
              <p class="text-sm text-gray-500">{{ record.date }} · 用时 {{ record.duration }}</p>
            </div>
          </div>
          <div class="text-right">
            <p class="text-lg font-semibold text-blue-600">{{ record.correct }}/{{ record.total }}</p>
            <p class="text-sm text-gray-500">答对/总题</p>
          </div>
        </div>
      </div>
      <div v-else class="text-center py-8 text-gray-500">暂无练习记录</div>
    </div>
  </div>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { getPracticeHistory } from '@/api/exam'

const router = useRouter()
const practiceHistory = ref([])

onMounted(async () => {
  try {
    const data = await getPracticeHistory()
    practiceHistory.value = data.results || []
  } catch (error) {
    console.error('加载练习历史失败:', error)
    practiceHistory.value = []
  }
})

const viewResult = (id) => {
  router.push(`/user/practice/result/${id}`)
}
</script>
