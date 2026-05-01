package com.exam.servlet;

import com.exam.dao.ExamDAO;
import com.exam.dao.QuestionDAO;
import com.exam.model.Exam;
import com.exam.model.Question;
import com.exam.util.AuthUtil;
import com.exam.util.JsonUtil;
import com.exam.util.RedisUtil;
import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.PrintWriter;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@WebServlet("/api/exams/*")
public class ExamServlet extends HttpServlet {
    
    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        response.setContentType("application/json;charset=UTF-8");
        PrintWriter out = response.getWriter();
        String pathInfo = request.getPathInfo();
        
        try {
            if (!AuthUtil.isAuthenticated(request)) {
                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                out.print("{\"error\": \"Unauthorized\"}");
                return;
            }
            
            int userId = AuthUtil.getUserId(request);
            
            if (pathInfo == null || pathInfo.equals("/")) {
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                out.print("{\"error\": \"Invalid path\"}");
            } else if (pathInfo.equals("/history/")) {
                handleGetExamHistory(userId, request, response, out);
            } else if (pathInfo.equals("/active/")) {
                handleGetActiveExam(userId, response, out);
            } else if (pathInfo.equals("/practice-history/")) {
                handleGetPracticeHistory(userId, request, response, out);
            } else {
                // /practice/{id}/result/
                if (pathInfo.startsWith("/practice/")) {
                    String[] parts = pathInfo.split("/");
                    if (parts.length >= 4 && "result".equals(parts[3])) {
                        int id = Integer.parseInt(parts[2]);
                        handleGetPracticeResult(id, userId, response, out);
                        return;
                    }
                }
                // /{id}/ or /{id}/result/
                String[] parts = pathInfo.split("/");
                if (parts.length >= 2) {
                    try {
                        int id = Integer.parseInt(parts[1]);
                        if (parts.length >= 3 && parts[2].equals("result")) {
                            handleGetExamResult(id, userId, response, out);
                        } else {
                            handleGetExam(id, userId, response, out);
                        }
                    } catch (NumberFormatException e) {
                        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                        out.print("{\"error\": \"Invalid exam ID\"}");
                    }
                } else {
                    response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                    out.print("{\"error\": \"Invalid path\"}");
                }
            }
        } catch (Exception e) {
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            out.print("{\"error\": \"" + e.getMessage() + "\"}");
        }
    }
    
    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        response.setContentType("application/json;charset=UTF-8");
        PrintWriter out = response.getWriter();
        String pathInfo = request.getPathInfo();
        
        try {
            if (!AuthUtil.isAuthenticated(request)) {
                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                out.print("{\"error\": \"Unauthorized\"}");
                return;
            }
            
            int userId = AuthUtil.getUserId(request);
            
            if (pathInfo == null || pathInfo.equals("/")) {
                handleCreateExam(userId, request, response, out);
            } else if (pathInfo.equals("/progress/")) {
                handleSaveExamProgress(userId, request, response, out);
            } else if (pathInfo.equals("/submit/")) {
                // 提交考试（不依赖exam ID，直接创建记录）
                handleSubmitExam(userId, request, response, out);
                } else {
                    response.setStatus(HttpServletResponse.SC_NOT_FOUND);
                    out.print("{\"error\": \"Not found\"}");
            }
        } catch (Exception e) {
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            out.print("{\"error\": \"" + e.getMessage() + "\"}");
        }
    }
    
    private void handleCreateExam(int userId, HttpServletRequest request, HttpServletResponse response, PrintWriter out)
            throws IOException, SQLException {
        BufferedReader reader = request.getReader();
        Map<String, Object> data = JsonUtil.readValueAsMap(reader);

        String type = "exam";
        if (data.containsKey("type") && data.get("type") != null) {
            type = String.valueOf(data.get("type"));
        }
        
        // 如果没有提供题目ID列表，则随机抽取100道题
        List<Integer> questionIds;
        if (data.containsKey("questionIds") && data.get("questionIds") != null) {
            @SuppressWarnings("unchecked")
            List<Object> ids = (List<Object>) data.get("questionIds");
            questionIds = new java.util.ArrayList<>();
            for (Object id : ids) {
                if (id instanceof Integer) {
                    questionIds.add((Integer) id);
                } else if (id instanceof Number) {
                    questionIds.add(((Number) id).intValue());
                }
            }
        } else {
            // 随机抽取100道题（不筛选类型）
            List<Question> randomQuestions = QuestionDAO.getRandomQuestions(100, null);
            questionIds = new java.util.ArrayList<>();
            for (Question q : randomQuestions) {
                questionIds.add(q.getId());
            }
        }
        
        // 只返回题目，不创建数据库记录
        List<Question> questions;
        Integer examId = null;
        if ("exam".equals(type)) {
            Exam exam = ExamDAO.createExamSession(userId, questionIds);
            if (exam == null) {
                response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
                out.print("{\"error\": \"Failed to create exam session\"}");
                return;
            }
            examId = exam.getId();
            questions = exam.getQuestions() != null ? exam.getQuestions() : new ArrayList<>();
        } else {
            questions = new ArrayList<>();
            for (Integer qId : questionIds) {
                Question q = QuestionDAO.getQuestionById(qId);
                if (q != null) {
                    questions.add(q);
                }
            }
        }
        
        Map<String, Object> result = new HashMap<>();
        if (examId != null) {
            result.put("examId", examId);
        }
        result.put("questions", questions);
        result.put("remainingSeconds", ExamDAO.EXAM_DURATION_MINUTES * 60);
        out.print(JsonUtil.writeValueAsString(result));
    }
    
    private void handleGetExam(int id, int userId, HttpServletResponse response, PrintWriter out)
            throws SQLException, IOException {
        Exam exam = ExamDAO.getExamById(id, userId);
        if (exam != null) {
            out.print(JsonUtil.writeValueAsString(exam));
        } else {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            out.print("{\"error\": \"Exam not found\"}");
        }
    }
    
    // 新的提交方法：不依赖exam ID，直接创建记录
    private void handleSubmitExam(int userId, HttpServletRequest request, HttpServletResponse response, PrintWriter out)
            throws IOException, SQLException {
        BufferedReader reader = request.getReader();
        Map<String, Object> data = JsonUtil.readValueAsMap(reader);
        
        // 获取题目ID列表和type
        @SuppressWarnings("unchecked")
        List<Object> questionIdsObj = (List<Object>) data.get("questionIds");
        List<Integer> questionIds = new ArrayList<>();
        for (Object idObj : questionIdsObj) {
            if (idObj instanceof Integer) {
                questionIds.add((Integer) idObj);
            } else if (idObj instanceof Number) {
                questionIds.add(((Number) idObj).intValue());
            }
        }
        
        String type = "exam";
        if (data.containsKey("type") && data.get("type") != null) {
            type = String.valueOf(data.get("type"));
        }
        Integer examId = null;
        if (data.containsKey("examId") && data.get("examId") != null) {
            try {
                examId = Integer.parseInt(String.valueOf(data.get("examId")));
            } catch (Exception ignored) {
            }
        }
        
        @SuppressWarnings("unchecked")
        Map<String, Object> answersMap = (Map<String, Object>) data.get("answers");
        Map<Integer, Object> answers = new HashMap<>();
        if (answersMap != null) {
            for (Map.Entry<String, Object> entry : answersMap.entrySet()) {
                int questionId = Integer.parseInt(entry.getKey());
                Object val = entry.getValue();
                if (val instanceof List) {
                    @SuppressWarnings("unchecked")
                    List<Object> listObj = (List<Object>) val;
                    List<Integer> listInt = new ArrayList<>();
                    for (Object o : listObj) {
                        if (o instanceof Number) listInt.add(((Number) o).intValue());
                        else {
                            try { listInt.add(Integer.parseInt(o.toString())); } catch (Exception ex) {}
                        }
                    }
                    answers.put(questionId, listInt);
                } else if (val instanceof Number) {
                    answers.put(questionId, Integer.valueOf(((Number) val).intValue()));
                } else if (val != null) {
                    try {
                        answers.put(questionId, Integer.valueOf(Integer.parseInt(val.toString())));
                    } catch (Exception ex) {
                        answers.put(questionId, val.toString());
                    }
                }
            }
        }
        
        // 创建并提交考试记录（一次性完成）/ 提交活动考试会话
        Exam exam;
        if ("exam".equals(type) && examId != null) {
            exam = ExamDAO.submitExamSession(examId, userId, answers);
        } else {
            exam = ExamDAO.submitExam(userId, questionIds, type, answers);
        }
        if (exam != null) {
            // 提交后清理缓存：用户练习/考试均会改变个人统计，须清除用户统计缓存；模拟考试还影响后台看板
            RedisUtil.deleteUserStats(userId);
            if ("exam".equals(type)) {
                RedisUtil.deleteAdminStats();
            }

            // 转换为前端期望的格式
            Map<String, Object> result = convertExamToResult(exam);
            out.print(JsonUtil.writeValueAsString(result));
        } else {
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            out.print("{\"error\": \"Failed to submit exam\"}");
        }
    }

    private void handleSaveExamProgress(int userId, HttpServletRequest request, HttpServletResponse response, PrintWriter out)
            throws IOException, SQLException {
        BufferedReader reader = request.getReader();
        Map<String, Object> data = JsonUtil.readValueAsMap(reader);
        Integer examId = null;
        if (data.containsKey("examId") && data.get("examId") != null) {
            examId = Integer.parseInt(String.valueOf(data.get("examId")));
        }
        if (examId == null) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            out.print("{\"error\": \"Missing examId\"}");
            return;
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> answersMap = (Map<String, Object>) data.get("answers");
        Map<Integer, Object> answers = new HashMap<>();
        if (answersMap != null) {
            for (Map.Entry<String, Object> entry : answersMap.entrySet()) {
                try {
                    answers.put(Integer.parseInt(entry.getKey()), entry.getValue());
                } catch (Exception ignored) {
                }
            }
        }
        boolean ok = ExamDAO.saveExamProgress(examId, userId, answers);
        out.print("{\"success\": " + ok + "}");
    }
    
    // 转换Exam对象为前端期望的格式
    private Map<String, Object> convertExamToResult(Exam exam) {
        Map<String, Object> result = new HashMap<>();
        result.put("id", exam.getId());
        result.put("score", exam.getScore() != null ? exam.getScore() : 0);
        result.put("passed", exam.isPassed());
        
        // 计算统计信息
        int correct = 0;
        int wrong = 0;
        int unanswered = 0;
        List<Map<String, Object>> wrongQuestions = new ArrayList<>();
        List<Map<String, Object>> questionResults = new ArrayList<>();
        
        int questionNumber = 1;
        for (Question q : exam.getQuestions()) {
            Object userAnswerObj = exam.getAnswers().get(q.getId());
            boolean isUnanswered = userAnswerObj == null;
            boolean isCorrect = false;

            if (!isUnanswered) {
                if ("multiple".equals(q.getType())) {
                    List<Integer> correctAnswers = q.getCorrectAnswers();
                    if (userAnswerObj instanceof List) {
                        @SuppressWarnings("unchecked")
                        List<Object> ulist = (List<Object>) userAnswerObj;
                        List<Integer> userList = new ArrayList<>();
                        for (Object o : ulist) {
                            if (o instanceof Number) userList.add(((Number) o).intValue());
                            else {
                                try { userList.add(Integer.parseInt(o.toString())); } catch (Exception ex) {}
                            }
                        }
                        if (correctAnswers != null && userList.size() == correctAnswers.size() && userList.containsAll(correctAnswers)) {
                            isCorrect = true;
                        }
                    } else if (userAnswerObj instanceof Number) {
                        // single numeric answer only correct if correctAnswers has size 1
                        if (correctAnswers != null && correctAnswers.size() == 1 && correctAnswers.contains(((Number) userAnswerObj).intValue())) {
                            isCorrect = true;
                        }
                    }
                } else {
                    int ua = -1;
                    if (userAnswerObj instanceof Number) ua = ((Number) userAnswerObj).intValue();
                    else {
                        try { ua = Integer.parseInt(userAnswerObj.toString()); } catch (Exception ex) { ua = -1; }
                    }
                    if (ua != -1 && ua == q.getCorrectAnswer()) {
                        isCorrect = true;
                    }
                }
            }

            Map<String, Object> questionResult = new HashMap<>();
            questionResult.put("id", q.getId());
            questionResult.put("number", questionNumber++);
            questionResult.put("question", q.getQuestion());
            questionResult.put("type", q.getType());
            questionResult.put("options", q.getOptions());
            questionResult.put("correctAnswer", q.getCorrectAnswer());
            questionResult.put("correctAnswers", q.getCorrectAnswers());
            questionResult.put("userAnswer", userAnswerObj);
            questionResult.put("explanation", q.getExplanation());
            questionResult.put("isCorrect", isCorrect);
            questionResult.put("unanswered", isUnanswered);
            questionResults.add(questionResult);

            if (isUnanswered) {
                unanswered++;
            } else {
                if (isCorrect) {
                    correct++;
                } else {
                    wrong++;
                    Map<String, Object> wrongQ = new HashMap<>();
                    wrongQ.put("id", q.getId());
                    wrongQ.put("question", q.getQuestion());
                    wrongQ.put("type", q.getType());
                    wrongQ.put("options", q.getOptions());
                    wrongQ.put("correctAnswer", q.getCorrectAnswer());
                    wrongQ.put("correctAnswers", q.getCorrectAnswers());
                    wrongQ.put("userAnswer", userAnswerObj);
                    wrongQ.put("explanation", q.getExplanation());
                    wrongQuestions.add(wrongQ);
                }
            }
        }
        
        result.put("correct", correct);
        result.put("wrong", wrong);
        result.put("unanswered", unanswered);
        questionResults.sort(Comparator.comparingInt(q -> ((Number) q.get("number")).intValue()));
        result.put("questionResults", questionResults);
        result.put("wrongQuestions", wrongQuestions);
        
        // 计算时长（从created_at到submitted_at）
        if (exam.getCreatedAt() != null && exam.getSubmittedAt() != null) {
            try {
                java.text.SimpleDateFormat sdf = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
                long start = sdf.parse(exam.getCreatedAt()).getTime();
                long end = sdf.parse(exam.getSubmittedAt()).getTime();
                long duration = (end - start) / 1000 / 60; // 分钟
                result.put("duration", duration + "分钟");
            } catch (Exception e) {
                result.put("duration", "未知");
        }
        } else {
            result.put("duration", "未知");
        }
        
        // 计算正确率
        int total = correct + wrong;
        double accuracy = total > 0 ? (double) correct / total * 100 : 0;
        result.put("accuracy", Math.round(accuracy));
        
        return result;
    }
    
    private void handleGetExamResult(int id, int userId, HttpServletResponse response, PrintWriter out)
            throws SQLException, IOException {
        Exam exam = ExamDAO.getExamResult(id, userId);
        if (exam != null) {
            // 转换为前端期望的格式
            Map<String, Object> result = convertExamToResult(exam);
            out.print(JsonUtil.writeValueAsString(result));
        } else {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            out.print("{\"error\": \"Exam result not found\"}");
        }
    }
    
    private void handleGetExamHistory(int userId, HttpServletRequest request, HttpServletResponse response, PrintWriter out)
            throws SQLException, IOException {
        int page = Integer.parseInt(request.getParameter("page") != null ? request.getParameter("page") : "1");
        int limit = Integer.parseInt(request.getParameter("limit") != null ? request.getParameter("limit") : 
                                     (request.getParameter("pageSize") != null ? request.getParameter("pageSize") : "20"));
        
        List<Exam> exams = ExamDAO.getExamHistory(userId, page, limit);
        
        // 转换为前端期望的格式
        List<Map<String, Object>> examList = new ArrayList<>();
        for (Exam exam : exams) {
            Map<String, Object> examMap = new HashMap<>();
            examMap.put("id", exam.getId());
            examMap.put("title", "模拟考试");
            examMap.put("passed", exam.isPassed());
            examMap.put("score", exam.getScore() != null ? exam.getScore() : 0);
            examMap.put("total", exam.getQuestions() != null ? exam.getQuestions().size() : 0);
            
            // 计算答对题目数（从score字段直接获取，避免查询题目详情）
            // score字段已经存储了答对的题目数
            int correct = exam.getScore() != null ? exam.getScore() : 0;
            examMap.put("correct", correct);
            
            // 格式化日期
            if (exam.getSubmittedAt() != null) {
                examMap.put("date", exam.getSubmittedAt());
            } else if (exam.getCreatedAt() != null) {
                examMap.put("date", exam.getCreatedAt());
            } else {
                examMap.put("date", "");
            }
            
            // 计算用时（分钟）
            String duration = "未知";
            if (exam.getCreatedAt() != null && exam.getSubmittedAt() != null) {
                try {
                    java.text.SimpleDateFormat sdf = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
                    java.util.Date start = sdf.parse(exam.getCreatedAt());
                    java.util.Date end = sdf.parse(exam.getSubmittedAt());
                    long diff = end.getTime() - start.getTime();
                    long minutes = diff / (1000 * 60);
                    duration = minutes + "分钟";
                } catch (Exception e) {
                    // 解析失败，使用默认值
                }
            }
            examMap.put("duration", duration);
            
            examList.add(examMap);
        }
        
        Map<String, Object> result = new HashMap<>();
        result.put("results", examList);
        out.print(JsonUtil.writeValueAsString(result));
    }

    private void handleGetPracticeResult(int id, int userId, HttpServletResponse response, PrintWriter out)
            throws SQLException, IOException {
        Exam practice = ExamDAO.getPracticeResult(id, userId);
        if (practice != null) {
            Map<String, Object> result = convertExamToResult(practice);
            result.put("passed", false);
            out.print(JsonUtil.writeValueAsString(result));
        } else {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            out.print("{\"error\": \"Practice result not found\"}");
        }
    }

    private void handleGetPracticeHistory(int userId, HttpServletRequest request, HttpServletResponse response, PrintWriter out)
            throws SQLException, IOException {
        int page = Integer.parseInt(request.getParameter("page") != null ? request.getParameter("page") : "1");
        int limit = Integer.parseInt(request.getParameter("limit") != null ? request.getParameter("limit") :
            (request.getParameter("pageSize") != null ? request.getParameter("pageSize") : "20"));

        List<Exam> practices = ExamDAO.getPracticeHistory(userId, page, limit);

        List<Map<String, Object>> practiceList = new ArrayList<>();
        for (Exam practice : practices) {
            Map<String, Object> map = new HashMap<>();
            map.put("id", practice.getId());
            map.put("title", "练习记录");
            map.put("passed", false);
            int correct = practice.getScore() != null ? practice.getScore() : 0;
            int total = practice.getQuestions() != null ? practice.getQuestions().size() : 0;
            map.put("score", correct);
            map.put("total", total);
            map.put("correct", correct);
            if (practice.getSubmittedAt() != null) {
                map.put("date", practice.getSubmittedAt());
            } else if (practice.getCreatedAt() != null) {
                map.put("date", practice.getCreatedAt());
            } else {
                map.put("date", "");
            }
            String duration = "未知";
            if (practice.getCreatedAt() != null && practice.getSubmittedAt() != null) {
                try {
                    java.text.SimpleDateFormat sdf = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
                    java.util.Date start = sdf.parse(practice.getCreatedAt());
                    java.util.Date end = sdf.parse(practice.getSubmittedAt());
                    long diff = end.getTime() - start.getTime();
                    duration = (diff / (1000 * 60)) + "分钟";
                } catch (Exception ignored) {
                }
            }
            map.put("duration", duration);
            practiceList.add(map);
        }

        Map<String, Object> result = new HashMap<>();
        result.put("results", practiceList);
        out.print(JsonUtil.writeValueAsString(result));
    }

    private void handleGetActiveExam(int userId, HttpServletResponse response, PrintWriter out)
            throws SQLException, IOException {
        Exam activeExam = ExamDAO.getActiveExamSession(userId);
        Map<String, Object> result = new HashMap<>();
        if (activeExam == null) {
            result.put("hasActiveExam", false);
            out.print(JsonUtil.writeValueAsString(result));
            return;
        }

        int currentExitCount = ExamDAO.incrementExamExitCount(activeExam.getId(), userId);
        result.put("currentExitCount", currentExitCount);

        if (currentExitCount >= 3) {
            Exam submitted = ExamDAO.submitExamSession(activeExam.getId(), userId, activeExam.getAnswers());
            result.put("hasActiveExam", false);
            result.put("forcedSubmit", true);
            result.put("reason", "exit_limit");
            result.put("resultId", submitted != null ? submitted.getId() : activeExam.getId());
            out.print(JsonUtil.writeValueAsString(result));
            return;
        }

        long remainingSeconds = 0;
        try {
            java.text.SimpleDateFormat sdf = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
            long start = sdf.parse(activeExam.getCreatedAt()).getTime();
            long now = System.currentTimeMillis();
            long elapsed = Math.max(0, (now - start) / 1000);
            remainingSeconds = (long) ExamDAO.EXAM_DURATION_MINUTES * 60 - elapsed;
        } catch (Exception ignored) {
            remainingSeconds = 0;
        }

        if (remainingSeconds <= 0) {
            Exam submitted = ExamDAO.submitExamSession(activeExam.getId(), userId, activeExam.getAnswers());
            result.put("hasActiveExam", false);
            result.put("expired", true);
            result.put("forcedSubmit", true);
            result.put("reason", "timeout");
            result.put("resultId", submitted != null ? submitted.getId() : activeExam.getId());
            out.print(JsonUtil.writeValueAsString(result));
            return;
        }

        result.put("hasActiveExam", true);
        result.put("examId", activeExam.getId());
        result.put("questions", activeExam.getQuestions() != null ? activeExam.getQuestions() : new ArrayList<>());
        result.put("answers", activeExam.getAnswers() != null ? activeExam.getAnswers() : new HashMap<>());
        result.put("remainingSeconds", remainingSeconds);
        out.print(JsonUtil.writeValueAsString(result));
    }
}

