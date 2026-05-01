<template>
  <div class="space-y-6">
    <div class="card">
      <h1 class="text-2xl font-bold text-gray-900 mb-2">题目搜索</h1>
      <p class="text-gray-600">按关键词或题型查询题目，仅支持查看题目详情。</p>
    </div>

    <div class="card">
      <div class="grid grid-cols-1 md:grid-cols-4 gap-4">
        <input
          v-model="filters.search"
          type="text"
          class="input-field md:col-span-2"
          placeholder="输入题目关键词..."
          @keyup.enter="searchQuestions"
        />
        <select v-model="filters.type" class="input-field">
          <option value="">全部题型</option>
          <option value="single">单选题</option>
          <option value="multiple">多选题</option>
          <option value="judge">判断题</option>
        </select>
        <button class="btn-primary" @click="searchQuestions">搜索</button>
      </div>
    </div>

    <div v-if="hasSearched" class="card">
      <div class="overflow-x-auto">
        <table class="min-w-full divide-y divide-gray-200">
          <thead class="bg-gray-50">
            <tr>
              <th class="px-4 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider">题型</th>
              <th class="px-4 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider">题目内容</th>
              <th class="px-4 py-3 text-right text-xs font-medium text-gray-500 uppercase tracking-wider">操作</th>
            </tr>
          </thead>
          <tbody class="bg-white divide-y divide-gray-200">
            <tr v-for="question in questions" :key="question.id" class="hover:bg-gray-50">
              <td class="px-4 py-3">
                <span class="px-2 py-1 text-xs rounded-full bg-blue-100 text-blue-700">{{ getTypeName(question.type) }}</span>
              </td>
              <td class="px-4 py-3 text-sm text-gray-700">
                <span class="line-clamp-1">{{ question.question }}</span>
              </td>
              <td class="px-4 py-3 text-right">
                <button class="text-primary-600 hover:text-primary-800 text-sm font-medium" @click="viewDetail(question)">
                  查看详情
                </button>
              </td>
            </tr>
          </tbody>
        </table>
      </div>

      <div v-if="questions.length === 0" class="text-center py-8 text-gray-500">暂无匹配题目</div>

      <div class="mt-4 flex items-center justify-between text-sm text-gray-600">
        <span>共 {{ totalCount }} 题</span>
        <div class="space-x-2">
          <button class="btn-secondary" :disabled="currentPage === 1" @click="currentPage--">上一页</button>
          <button class="btn-secondary" :disabled="currentPage * pageSize >= totalCount" @click="currentPage++">下一页</button>
        </div>
      </div>
    </div>

    <div v-else class="card text-center py-10 text-gray-500">
      请输入关键词后点击搜索查看题目
    </div>

    <div v-if="viewingQuestion" class="fixed inset-0 bg-black bg-opacity-50 flex items-center justify-center z-50 p-4">
      <div class="bg-white rounded-lg max-w-3xl w-full max-h-[90vh] overflow-y-auto">
        <div class="p-6 space-y-4">
          <div class="flex items-center justify-between">
            <h2 class="text-xl font-bold text-gray-900">题目详情</h2>
            <button class="text-gray-400 hover:text-gray-600" @click="viewingQuestion = null">
              <svg class="h-6 w-6" fill="none" stroke="currentColor" viewBox="0 0 24 24">
                <path stroke-linecap="round" stroke-linejoin="round" stroke-width="2" d="M6 18L18 6M6 6l12 12" />
              </svg>
            </button>
          </div>
          <div class="text-sm text-gray-500">题型：{{ getTypeName(viewingQuestion.type) }}</div>
          <div class="text-gray-900 font-medium">{{ viewingQuestion.question }}</div>
          <div v-if="viewingQuestion.image" class="mt-2">
            <img :src="getImageUrl(viewingQuestion.image)" alt="题目图片" class="max-w-full h-auto rounded border border-gray-200" />
          </div>
          <div class="space-y-2">
            <div
              v-for="(option, idx) in viewingQuestion.options"
              :key="idx"
              class="p-3 border rounded-lg"
              :class="isCorrectOption(idx, viewingQuestion) ? 'border-green-400 bg-green-50' : 'border-gray-200'"
            >
              <span class="font-medium mr-2">{{ String.fromCharCode(65 + idx) }}.</span>
              <span>{{ option }}</span>
            </div>
          </div>
          <div class="text-sm text-gray-700">
            <span class="font-semibold">解析：</span>{{ viewingQuestion.explanation || '暂无解析' }}
          </div>
          <div class="text-right">
            <button class="btn-primary" @click="viewingQuestion = null">关闭</button>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { reactive, ref, onMounted, watch } from 'vue'
import { getQuestions } from '@/api/questions'
import { getImageUrl } from '@/api/images'

const filters = reactive({ search: '', type: '' })
const questions = ref([])
const viewingQuestion = ref(null)
const currentPage = ref(1)
const pageSize = ref(10)
const totalCount = ref(0)
const hasSearched = ref(false)

const loadQuestions = async () => {
  try {
    const data = await getQuestions({
      search: filters.search || undefined,
      type: filters.type || undefined,
      page: currentPage.value,
      page_size: pageSize.value
    })
    questions.value = data.results || []
    totalCount.value = data.count || 0
  } catch (error) {
    console.error('加载题目失败:', error)
    questions.value = []
    totalCount.value = 0
  }
}

const searchQuestions = async () => {
  hasSearched.value = true
  currentPage.value = 1
  await loadQuestions()
}

const viewDetail = (question) => {
  viewingQuestion.value = question
}

const isCorrectOption = (idx, question) => {
  if (question.type === 'multiple' && Array.isArray(question.correctAnswers)) {
    return question.correctAnswers.map(Number).includes(idx)
  }
  return Number(question.correctAnswer) === idx
}

const getTypeName = (type) => {
  if (type === 'single') return '单选题'
  if (type === 'multiple') return '多选题'
  if (type === 'judge') return '判断题'
  return type
}

watch(currentPage, () => {
  loadQuestions()
})

onMounted(() => {
  // 默认不展示任何题目，等待用户主动搜索
})
</script>
