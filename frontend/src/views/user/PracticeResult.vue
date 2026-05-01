<template>
  <div class="max-w-5xl mx-auto space-y-6">
    <div class="card text-center">
      <h1 class="text-3xl font-bold mb-2 text-blue-600">本次练习结果</h1>
      <p class="text-5xl font-bold text-gray-900 my-6">{{ result.correct }}/{{ result.total }}</p>
      <p class="text-gray-600 mb-6">
        答对 {{ result.correct }} 题，答错 {{ result.wrong }} 题，未答 {{ result.unanswered }} 题
      </p>
      <div class="flex items-center justify-center space-x-4">
        <button @click="$router.push('/user/practice')" class="btn-primary">继续练习</button>
        <button @click="$router.push('/user/practice/history')" class="btn-secondary">返回记录</button>
      </div>
    </div>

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

    <div v-if="questionResults.length > 0" class="card space-y-6">
      <h2 class="text-xl font-bold text-gray-900">本次练习答题卡</h2>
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
        <h3 class="text-lg font-medium text-gray-900">{{ selectedQuestion.question }}</h3>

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
              <span v-if="isCorrectOption(optIndex, selectedQuestion)" class="ml-auto text-green-600 font-medium">正确答案</span>
              <span v-else-if="isUserSelectedOption(optIndex, selectedQuestion)" class="ml-auto text-red-600 font-medium">您的答案</span>
            </div>
          </div>
        </div>
        <div class="rounded-lg border border-blue-200 bg-blue-50 p-4 text-sm text-blue-900">
          <p><span class="font-semibold">作答结果：</span>{{ getQuestionResultText(selectedQuestion) }}</p>
          <p class="mt-1"><span class="font-semibold">解析：</span>{{ selectedQuestion.explanation || '暂无解析' }}</p>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref, computed, watch, onMounted } from 'vue'
import { useRoute } from 'vue-router'
import { getPracticeResult } from '@/api/exam'

const route = useRoute()
const questionResults = ref([])
const selectedQuestionId = ref(null)
const result = ref({ correct: 0, wrong: 0, unanswered: 0, total: 0, accuracy: 0, duration: '0分钟' })

const selectedQuestion = computed(() => {
  if (!questionResults.value.length) return null
  return questionResults.value.find(q => q.id === selectedQuestionId.value) || questionResults.value[0]
})

watch(questionResults, (list) => {
  if (list.length && !list.some(q => q.id === selectedQuestionId.value)) {
    selectedQuestionId.value = list[0].id
  }
}, { immediate: true })

onMounted(async () => {
  try {
    const data = await getPracticeResult(route.params.id)
    questionResults.value = data.questionResults || []
    result.value = {
      correct: data.correct || 0,
      wrong: data.wrong || 0,
      unanswered: data.unanswered || 0,
      total: (data.correct || 0) + (data.wrong || 0) + (data.unanswered || 0),
      accuracy: data.accuracy || 0,
      duration: data.duration || '未知'
    }
  } catch (error) {
    console.error('加载练习结果失败:', error)
  }
})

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

const isUserSelectedOption = (index, question) => getUserAnswerList(question).includes(index)

const getOptionResultClass = (index, question) => {
  if (isCorrectOption(index, question)) return 'border-green-500 bg-green-50'
  if (isUserSelectedOption(index, question)) return 'border-red-500 bg-red-50'
  return 'border-gray-200'
}

const getQuestionTagClass = (question) => {
  if (question.unanswered) return 'bg-gray-100 text-gray-700'
  if (question.isCorrect) return 'bg-green-100 text-green-700'
  return 'bg-red-100 text-red-700'
}

const getCardItemClass = (question) => {
  const base = question.unanswered ? 'bg-gray-100 text-gray-700 border-gray-300' : question.isCorrect ? 'bg-green-100 text-green-700 border-green-300' : 'bg-red-100 text-red-700 border-red-300'
  return selectedQuestion.value && selectedQuestion.value.id === question.id ? `${base} ring-2 ring-primary-500` : base
}

const getQuestionResultText = (question) => question.unanswered ? '未作答' : (question.isCorrect ? '答对' : '答错')

const getTypeName = (type) => {
  if (type === 'single') return '单选题'
  if (type === 'multiple') return '多选题'
  if (type === 'judge') return '判断题'
  return type
}
</script>
