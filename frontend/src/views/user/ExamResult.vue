<template>
  <div class="max-w-5xl mx-auto space-y-6">
    <!-- 成绩卡片 -->
    <div class="card text-center">
      <div
        class="inline-flex h-24 w-24 rounded-full items-center justify-center mx-auto mb-4"
        :class="result.passed ? 'bg-green-100' : 'bg-red-100'"
      >
        <svg
          v-if="result.passed"
          class="h-12 w-12 text-green-600"
          fill="none"
          stroke="currentColor"
          viewBox="0 0 24 24"
        >
          <path stroke-linecap="round" stroke-linejoin="round" stroke-width="2" d="M5 13l4 4L19 7" />
        </svg>
        <svg
          v-else
          class="h-12 w-12 text-red-600"
          fill="none"
          stroke="currentColor"
          viewBox="0 0 24 24"
        >
          <path stroke-linecap="round" stroke-linejoin="round" stroke-width="2" d="M6 18L18 6M6 6l12 12" />
        </svg>
      </div>

      <h1
        class="text-3xl font-bold mb-2"
        :class="result.passed ? 'text-green-600' : 'text-red-600'"
      >
        {{ result.passed ? '恭喜通过！' : '未通过考试' }}
      </h1>
      
      <p class="text-5xl font-bold text-gray-900 my-6">{{ result.score }}</p>
      <p class="text-gray-600 mb-6">
        答对 {{ result.correct }} 题，答错 {{ result.wrong }} 题，未答 {{ result.unanswered }} 题
      </p>

      <div class="flex items-center justify-center space-x-4">
        <button @click="$router.push('/user/exam')" class="btn-primary">
          再考一次
        </button>
        <button @click="$router.push('/user/dashboard')" class="btn-secondary">
          返回首页
        </button>
      </div>
    </div>

    <!-- 统计信息 -->
    <div class="grid grid-cols-1 md:grid-cols-4 gap-4">
      <div class="card text-center">
        <p class="text-gray-600 text-sm mb-1">用时</p>
        <p class="text-2xl font-bold text-gray-900">{{ result.duration }}</p>
      </div>
      <div class="card text-center">
        <p class="text-gray-600 text-sm mb-1">正确率</p>
        <p class="text-2xl font-bold text-green-600">{{ result.accuracy }}%</p>
      </div>
      <div class="card text-center">
        <p class="text-gray-600 text-sm mb-1">答对</p>
        <p class="text-2xl font-bold text-green-600">{{ result.correct }}</p>
      </div>
      <div class="card text-center">
        <p class="text-gray-600 text-sm mb-1">答错</p>
        <p class="text-2xl font-bold text-red-600">{{ result.wrong }}</p>
      </div>
    </div>

    <!-- 答题卡 -->
    <div v-if="questionResults.length > 0" class="card space-y-6">
      <h2 class="text-xl font-bold text-gray-900">本场考试答题卡</h2>

      <div class="p-4 rounded-lg border border-gray-200 bg-gray-50">
        <div class="flex flex-wrap gap-2">
          <button
            v-for="question in questionResults"
            :key="question.id"
            @click="selectedQuestionId = question.id"
            class="w-10 h-10 rounded-md text-sm font-semibold border transition-all"
            :class="getCardItemClass(question)"
          >
            {{ question.number }}
          </button>
        </div>
      </div>

      <div v-if="selectedQuestion" class="space-y-4">
        <div class="flex items-start justify-between">
          <span class="px-3 py-1 text-sm font-medium rounded-full" :class="getQuestionTagClass(selectedQuestion)">
            第 {{ selectedQuestion.number }} 题
          </span>
          <span class="text-sm text-gray-500">{{ getTypeName(selectedQuestion.type) }}</span>
        </div>

        <h3 class="text-lg font-medium text-gray-900">
          {{ selectedQuestion.question }}
        </h3>

        <div class="space-y-2">
          <div
            v-for="(option, optIndex) in selectedQuestion.options"
            :key="optIndex"
            class="p-3 rounded-lg border-2"
            :class="getOptionResultClass(optIndex, selectedQuestion)"
          >
            <div class="flex items-center">
              <span class="font-medium mr-2">{{ String.fromCharCode(65 + optIndex) }}.</span>
              <span>{{ option }}</span>
              <span v-if="isCorrectOption(optIndex, selectedQuestion)" class="ml-auto text-green-600 font-medium">
                正确答案
              </span>
              <span v-else-if="isUserSelectedOption(optIndex, selectedQuestion)" class="ml-auto text-red-600 font-medium">
                您的答案
              </span>
            </div>
          </div>
        </div>

        <div class="rounded-lg border border-blue-200 bg-blue-50 p-4 text-sm text-blue-900">
          <p><span class="font-semibold">作答结果：</span>{{ getQuestionResultText(selectedQuestion) }}</p>
          <p class="mt-1"><span class="font-semibold">解析：</span>{{ selectedQuestion.explanation || '暂无解析' }}</p>
        </div>
      </div>

      <div v-else class="text-center py-6 text-gray-500">
        暂无题目。
      </div>
    </div>

    <div v-else class="card text-center py-8">
      <svg class="mx-auto h-16 w-16 text-green-500 mb-4" fill="none" stroke="currentColor" viewBox="0 0 24 24">
        <path stroke-linecap="round" stroke-linejoin="round" stroke-width="2" d="M9 12l2 2 4-4m6 2a9 9 0 11-18 0 9 9 0 0118 0z" />
      </svg>
      <h3 class="text-lg font-medium text-gray-900 mb-2">暂无题目详情</h3>
      <p class="text-gray-600">当前考试结果未包含题目明细，请稍后重试。</p>
    </div>
  </div>
</template>

<script setup>
import { ref, onMounted, computed, watch } from 'vue'
import { useRoute } from 'vue-router'
import { getExamResult } from '@/api/exam'

const route = useRoute()

const result = ref({
  score: 0,
  correct: 0,
  wrong: 0,
  unanswered: 0,
  passed: false,
  duration: '0分钟',
  accuracy: 0
})

const questionResults = ref([])
const selectedQuestionId = ref(null)

const selectedQuestion = computed(() => {
  if (!questionResults.value.length) return null
  const found = questionResults.value.find(q => q.id === selectedQuestionId.value)
  return found || questionResults.value[0]
})

watch(questionResults, (list) => {
  if (!list.length) {
    selectedQuestionId.value = null
    return
  }
  if (!list.some(q => q.id === selectedQuestionId.value)) {
    selectedQuestionId.value = list[0].id
  }
}, { immediate: true })

onMounted(async () => {
  await loadResult()
})

const loadResult = async () => {
  try {
    const data = await getExamResult(route.params.id)
    result.value = data
    if (data.questionResults && data.questionResults.length > 0) {
      questionResults.value = data.questionResults
    } else {
      // 兼容旧接口：仅返回错题时仍可展示
      // 将旧的 wrongQuestions 映射为 questionResults 的兼容结构
      const fallback = (data.wrongQuestions || []).map((q, idx) => ({
        id: q.id || idx,
        number: q.number || (idx + 1),
        question: q.question,
        type: q.type,
        options: q.options || [],
        correctAnswer: q.correctAnswer,
        correctAnswers: q.correctAnswers,
        userAnswer: q.userAnswer,
        explanation: q.explanation,
        isCorrect: false,
        unanswered: false
      }))
      questionResults.value = fallback
    }
    if (questionResults.value.length > 0) {
      selectedQuestionId.value = questionResults.value[0].id
    }
  } catch (error) {
    console.error('加载考试结果失败:', error)
    result.value = {
      score: 0,
      correct: 0,
      wrong: 0,
      unanswered: 0,
      passed: false,
      duration: '0分钟',
      accuracy: 0
    }
    questionResults.value = []
    alert('加载考试结果失败，请稍后重试')
  }
}

const getOptionResultClass = (index, question) => {
  if (isCorrectOption(index, question)) {
    return 'border-green-500 bg-green-50'
  }
  if (isUserSelectedOption(index, question)) {
    return 'border-red-500 bg-red-50'
  }
  return 'border-gray-200'
}

const isCorrectOption = (index, question) => {
  if (question.type === 'multiple' && Array.isArray(question.correctAnswers)) {
    return question.correctAnswers.map(Number).includes(index)
  }
  return index === Number(question.correctAnswer)
}

const getUserAnswerList = (question) => {
  if (question.unanswered || question.userAnswer == null) return []
  if (Array.isArray(question.userAnswer)) {
    return question.userAnswer.map(v => Number(v)).filter(v => Number.isInteger(v))
  }
  const val = Number(question.userAnswer)
  return Number.isInteger(val) ? [val] : []
}

const isUserSelectedOption = (index, question) => {
  return getUserAnswerList(question).includes(index)
}

const getQuestionTagClass = (question) => {
  if (question.unanswered) {
    return 'bg-gray-100 text-gray-700'
  }
  if (question.isCorrect) {
    return 'bg-green-100 text-green-700'
  }
  return 'bg-red-100 text-red-700'
}

const getCardItemClass = (question) => {
  const base = question.unanswered
    ? 'bg-gray-100 text-gray-700 border-gray-300'
    : question.isCorrect
      ? 'bg-green-100 text-green-700 border-green-300'
      : 'bg-red-100 text-red-700 border-red-300'
  return selectedQuestion.value && selectedQuestion.value.id === question.id
    ? `${base} ring-2 ring-primary-500`
    : base
}

const getQuestionResultText = (question) => {
  if (question.unanswered) return '未作答'
  if (question.isCorrect) return '答对'
  return '答错'
}

const getTypeName = (type) => {
  if (type === 'single') return '单选题'
  if (type === 'multiple') return '多选题'
  if (type === 'judge') return '判断题'
  return type
}
</script>