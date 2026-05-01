import apiClient from './client'

// 创建考试
export const createExam = (data) => {
  return apiClient.post('/exams/', data)
}

// 获取当前未完成考试（用于断点续考）
export const getActiveExam = () => {
  return apiClient.get('/exams/active/')
}

// 保存考试进度
export const saveExamProgress = (examId, answers) => {
  return apiClient.post('/exams/progress/', { examId, answers })
}

// 获取考试详情
export const getExam = (id) => {
  return apiClient.get(`/exams/${id}/`)
}

// 提交考试答案
export const submitExam = (questionIds, answers, type = 'exam', examId = null) => {
  const payload = { questionIds, answers, type }
  if (examId != null) {
    payload.examId = examId
  }
  return apiClient.post(`/exams/submit/`, payload)
}

// 获取考试结果
export const getExamResult = (id) => {
  return apiClient.get(`/exams/${id}/result/`)
}

// 获取用户考试历史
export const getExamHistory = (params) => {
  return apiClient.get('/exams/history/', { params })
}

// 获取用户练习历史
export const getPracticeHistory = (params) => {
  return apiClient.get('/exams/practice-history/', { params })
}

// 获取练习结果
export const getPracticeResult = (id) => {
  return apiClient.get(`/exams/practice/${id}/result/`)
}
