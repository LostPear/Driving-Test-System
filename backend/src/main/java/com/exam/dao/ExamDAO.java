package com.exam.dao;

import com.exam.model.Exam;
import com.exam.model.Question;
import com.exam.util.DBUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.*;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class ExamDAO {
    private static final ObjectMapper mapper = new ObjectMapper();
    public static final int EXAM_DURATION_MINUTES = 45;
    
    /**
     * 创建考试（仅用于兼容，实际已不再使用）
     * 新版本中，考试在提交时一次性创建
     */
    @Deprecated
    public static Exam createExam(int userId, List<Integer> questionIds, String type) throws SQLException {
        // 此方法在新结构中已不再使用，因为考试是提交时一次性创建的
        // 为了向后兼容，返回一个临时Exam对象
        Exam exam = new Exam();
        exam.setUserId(userId);
        exam.setType(type != null ? type : "exam");
        exam.setAnswers(new HashMap<>());
        exam.setPassed(false);
        
        List<Question> questions = new ArrayList<>();
        for (Integer qId : questionIds) {
            Question q = QuestionDAO.getQuestionById(qId);
            if (q != null) {
                questions.add(q);
            }
        }
        exam.setQuestions(questions);
        
        return exam;
    }
    
    /**
     * 根据ID获取考试记录（使用JSON字段快速查询）
     */
    public static Exam getExamById(int id, int userId) throws SQLException {
        Connection conn = DBUtil.getConnection();
        try {
            String sql = "SELECT * FROM exam_records WHERE id = ? AND user_id = ?";
            PreparedStatement stmt = conn.prepareStatement(sql);
            stmt.setInt(1, id);
            stmt.setInt(2, userId);
            
            ResultSet rs = stmt.executeQuery();
            if (rs.next()) {
                return mapResultSetToExam(rs);
            }
            return null;
        } finally {
            DBUtil.closeConnection(conn);
        }
    }

    /**
     * 创建考试会话（进入考试时即落库，submitted_at为空）
     */
    public static Exam createExamSession(int userId, List<Integer> questionIds) throws SQLException {
        Connection conn = DBUtil.getConnection();
        try {
            String questionsJson = mapper.writeValueAsString(questionIds);
            String answersJson = mapper.writeValueAsString(new HashMap<Integer, Object>());
            String sql = "INSERT INTO exam_records (user_id, questions, answers, total_questions, passed, created_at, submitted_at) VALUES (?, ?, ?, ?, 0, NOW(), NULL)";
            PreparedStatement stmt = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            stmt.setInt(1, userId);
            stmt.setString(2, questionsJson);
            stmt.setString(3, answersJson);
            stmt.setInt(4, questionIds.size());
            stmt.executeUpdate();

            ResultSet generatedKeys = stmt.getGeneratedKeys();
            if (generatedKeys.next()) {
                int recordId = generatedKeys.getInt(1);
                return getExamById(recordId, userId);
            }
            return null;
        } catch (Exception e) {
            throw new SQLException(e);
        } finally {
            DBUtil.closeConnection(conn);
        }
    }

    /**
     * 获取用户当前未提交的考试会话（最新一条）
     */
    public static Exam getActiveExamSession(int userId) throws SQLException {
        Connection conn = DBUtil.getConnection();
        try {
            String sql = "SELECT * FROM exam_records WHERE user_id = ? AND submitted_at IS NULL ORDER BY created_at DESC LIMIT 1";
            PreparedStatement stmt = conn.prepareStatement(sql);
            stmt.setInt(1, userId);
            ResultSet rs = stmt.executeQuery();
            if (rs.next()) {
                return mapResultSetToExam(rs);
            }
            return null;
        } finally {
            DBUtil.closeConnection(conn);
        }
    }

    /**
     * 用户重新进入考试页面时，累计退出次数 +1（复用 duration_minutes 存储活动会话退出次数）
     */
    public static int incrementExamExitCount(int examId, int userId) throws SQLException {
        Connection conn = DBUtil.getConnection();
        try {
            String updateSql = "UPDATE exam_records SET duration_minutes = COALESCE(duration_minutes, 0) + 1 WHERE id = ? AND user_id = ? AND submitted_at IS NULL";
            PreparedStatement updateStmt = conn.prepareStatement(updateSql);
            updateStmt.setInt(1, examId);
            updateStmt.setInt(2, userId);
            updateStmt.executeUpdate();

            String querySql = "SELECT COALESCE(duration_minutes, 0) AS exit_count FROM exam_records WHERE id = ? AND user_id = ?";
            PreparedStatement queryStmt = conn.prepareStatement(querySql);
            queryStmt.setInt(1, examId);
            queryStmt.setInt(2, userId);
            ResultSet rs = queryStmt.executeQuery();
            if (rs.next()) {
                return rs.getInt("exit_count");
            }
            return 0;
        } finally {
            DBUtil.closeConnection(conn);
        }
    }

    /**
     * 保存考试进度（仅更新答案，不交卷）
     */
    public static boolean saveExamProgress(int examId, int userId, Map<Integer, Object> answers) throws SQLException {
        Connection conn = DBUtil.getConnection();
        try {
            String answersJson = mapper.writeValueAsString(answers != null ? answers : new HashMap<Integer, Object>());
            String sql = "UPDATE exam_records SET answers = ? WHERE id = ? AND user_id = ? AND submitted_at IS NULL";
            PreparedStatement stmt = conn.prepareStatement(sql);
            stmt.setString(1, answersJson);
            stmt.setInt(2, examId);
            stmt.setInt(3, userId);
            int affected = stmt.executeUpdate();
            return affected > 0;
        } catch (Exception e) {
            throw new SQLException(e);
        } finally {
            DBUtil.closeConnection(conn);
        }
    }

    /**
     * 提交已创建的考试会话
     */
    public static Exam submitExamSession(int examId, int userId, Map<Integer, Object> newAnswers) throws SQLException {
        Connection conn = DBUtil.getConnection();
        try {
            conn.setAutoCommit(false);

            String lockSql = "SELECT * FROM exam_records WHERE id = ? AND user_id = ? FOR UPDATE";
            PreparedStatement lockStmt = conn.prepareStatement(lockSql);
            lockStmt.setInt(1, examId);
            lockStmt.setInt(2, userId);
            ResultSet rs = lockStmt.executeQuery();
            if (!rs.next()) {
                conn.rollback();
                return null;
            }

            Exam exam = mapResultSetToExam(rs);
            if (exam.getSubmittedAt() != null) {
                conn.commit();
                return exam;
            }

            Map<Integer, Object> mergedAnswers = new HashMap<>();
            if (exam.getAnswers() != null) {
                mergedAnswers.putAll(exam.getAnswers());
            }
            if (newAnswers != null) {
                mergedAnswers.putAll(newAnswers);
            }

            int score = 0;
            int total = exam.getQuestions() != null ? exam.getQuestions().size() : 0;
            if (exam.getQuestions() != null) {
                for (Question q : exam.getQuestions()) {
                    Object userAnswerObj = mergedAnswers.get(q.getId());
                    if (userAnswerObj == null) {
                        continue;
                    }
                    boolean isCorrect = false;
                    List<Integer> correctAnswersList = q.getCorrectAnswers();
                    if ("multiple".equals(q.getType())) {
                        if (userAnswerObj instanceof List) {
                            @SuppressWarnings("unchecked")
                            List<Object> userListObj = (List<Object>) userAnswerObj;
                            List<Integer> userList = new ArrayList<>();
                            for (Object o : userListObj) {
                                if (o instanceof Number) userList.add(((Number) o).intValue());
                                else {
                                    try { userList.add(Integer.parseInt(o.toString())); } catch (Exception ignored) {}
                                }
                            }
                            if (correctAnswersList != null && userList.size() == correctAnswersList.size() && userList.containsAll(correctAnswersList)) {
                                isCorrect = true;
                            }
                        } else if (userAnswerObj instanceof Number) {
                            int val = ((Number) userAnswerObj).intValue();
                            if (correctAnswersList != null && correctAnswersList.size() == 1 && correctAnswersList.contains(val)) {
                                isCorrect = true;
                            }
                        }
                    } else {
                        int ua = -1;
                        if (userAnswerObj instanceof Number) ua = ((Number) userAnswerObj).intValue();
                        else {
                            try { ua = Integer.parseInt(userAnswerObj.toString()); } catch (Exception ignored) { ua = -1; }
                        }
                        if (ua != -1 && ua == q.getCorrectAnswer()) {
                            isCorrect = true;
                        }
                    }
                    if (isCorrect) {
                        score++;
                    }
                }
            }

            boolean passed = total > 0 && score >= (total * 0.9);
            String answersJson = mapper.writeValueAsString(mergedAnswers);
            String updateSql = "UPDATE exam_records SET answers = ?, score = ?, total_questions = ?, passed = ?, duration_minutes = TIMESTAMPDIFF(MINUTE, created_at, NOW()), submitted_at = NOW() WHERE id = ? AND user_id = ? AND submitted_at IS NULL";
            PreparedStatement updateStmt = conn.prepareStatement(updateSql);
            updateStmt.setString(1, answersJson);
            updateStmt.setInt(2, score);
            updateStmt.setInt(3, total);
            updateStmt.setBoolean(4, passed);
            updateStmt.setInt(5, examId);
            updateStmt.setInt(6, userId);
            updateStmt.executeUpdate();

            conn.commit();
            return getExamById(examId, userId);
        } catch (Exception e) {
            try {
                conn.rollback();
            } catch (Exception ignored) {
            }
            throw new SQLException("提交失败: " + e.getMessage(), e);
        } finally {
            try {
                conn.setAutoCommit(true);
            } catch (Exception ignored) {
            }
            DBUtil.closeConnection(conn);
        }
    }
    
    /**
     * 提交考试或练习（仅使用JSON字段，不维护关联表以提升性能）
     */
    public static Exam submitExam(int userId, List<Integer> questionIds, String type, Map<Integer, Object> answers) throws SQLException {
        Connection conn = DBUtil.getConnection();
        int recordId = 0;
        try {
            conn.setAutoCommit(false); // 开启事务
            
            // 计算分数和正确性
            int score = 0;
            int total = questionIds.size();
            int practiceCorrectCount = 0;
            int practiceWrongCount = 0;
            int practiceAnsweredCount = 0;

            for (Integer questionId : questionIds) {
                Question q = QuestionDAO.getQuestionById(questionId);
                if (q != null) {
                    Object userAnswerObj = answers.get(questionId);
                    if (userAnswerObj != null) {
                        boolean isCorrect = false;
                        List<Integer> correctAnswersList = q.getCorrectAnswers();
                        if ("multiple".equals(q.getType())) {
                            if (userAnswerObj instanceof List) {
                                @SuppressWarnings("unchecked")
                                List<Object> userListObj = (List<Object>) userAnswerObj;
                                List<Integer> userList = new ArrayList<>();
                                for (Object o : userListObj) {
                                    if (o instanceof Number) {
                                        userList.add(((Number) o).intValue());
                                    } else {
                                        try { userList.add(Integer.parseInt(o.toString())); } catch (Exception ex) {}
                                    }
                                }
                                // consider correct only if sets are equal
                                if (correctAnswersList != null) {
                                    if (userList.size() == correctAnswersList.size() && userList.containsAll(correctAnswersList)) {
                                        isCorrect = true;
                                    }
                                }
                            } else if (userAnswerObj instanceof Number) {
                                // single number answer: only correct if correctAnswersList has size 1 and contains it
                                int val = ((Number) userAnswerObj).intValue();
                                if (correctAnswersList != null && correctAnswersList.size() == 1 && correctAnswersList.contains(val)) {
                                    isCorrect = true;
                                }
                            } else {
                                // other types: try parse
                                try {
                                    int val = Integer.parseInt(userAnswerObj.toString());
                                    if (correctAnswersList != null && correctAnswersList.size() == 1 && correctAnswersList.contains(val)) {
                                        isCorrect = true;
                                    }
                                } catch (Exception ex) {
                                    // ignore
                                }
                            }
                        } else {
                            int ua = -1;
                            if (userAnswerObj instanceof Number) {
                                ua = ((Number) userAnswerObj).intValue();
                            } else {
                                try { ua = Integer.parseInt(userAnswerObj.toString()); } catch (Exception ex) { ua = -1; }
                            }
                            if (ua != -1 && ua == q.getCorrectAnswer()) {
                                isCorrect = true;
                            }
                        }
                        if (isCorrect) {
                            score++;
                            practiceCorrectCount++;
                            practiceAnsweredCount++;
                        } else {
                            practiceWrongCount++;
                            practiceAnsweredCount++;
                        }
                    }
                }
            }
            
            boolean passed = score >= (total * 0.9); // 90分及格
            
            // 转换为JSON格式
            String questionsJson = mapper.writeValueAsString(questionIds);
            String answersJson = mapper.writeValueAsString(answers);
            
            if ("exam".equals(type)) {
                // 插入考试记录（仅使用JSON字段，不维护关联表以提升性能）
                String sql = "INSERT INTO exam_records (user_id, questions, answers, score, total_questions, passed, created_at, submitted_at) VALUES (?, ?, ?, ?, ?, ?, NOW(), NOW())";
                PreparedStatement stmt = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
                stmt.setInt(1, userId);
                stmt.setString(2, questionsJson);
                stmt.setString(3, answersJson);
                stmt.setInt(4, score);
                stmt.setInt(5, total);
                stmt.setBoolean(6, passed);
                stmt.executeUpdate();
                
                ResultSet generatedKeys = stmt.getGeneratedKeys();
                if (generatedKeys.next()) {
                    recordId = generatedKeys.getInt(1);
                }
                stmt.close();
                
                // 注意：不维护关联表（exam_record_questions和exam_record_answers）
                // 关联表仅用于ER图展示，实际运行时使用JSON字段查询，性能更好
                
                conn.commit();
            } else {
                // 插入练习记录（仅使用JSON字段，不维护关联表以提升性能）
                String sql = "INSERT INTO practice_records (user_id, questions, answers, total_questions, correct_count, wrong_count, created_at, submitted_at) VALUES (?, ?, ?, ?, ?, ?, NOW(), NOW())";
                PreparedStatement stmt = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
                stmt.setInt(1, userId);
                stmt.setString(2, questionsJson);
                stmt.setString(3, answersJson);
                stmt.setInt(4, practiceAnsweredCount);
                stmt.setInt(5, practiceCorrectCount);
                stmt.setInt(6, practiceWrongCount);
                stmt.executeUpdate();
                
                ResultSet generatedKeys = stmt.getGeneratedKeys();
                if (generatedKeys.next()) {
                    recordId = generatedKeys.getInt(1);
                }
                stmt.close();
                
                // 注意：不维护关联表（practice_record_questions和practice_record_answers）
                // 关联表仅用于ER图展示，实际运行时使用JSON字段查询，性能更好
                
                conn.commit();
            }
        } catch (Exception e) {
            if (conn != null) {
                try {
                    conn.rollback();
                } catch (SQLException ex) {
                    // Ignore
                }
            }
            throw new SQLException("提交失败: " + e.getMessage(), e);
        } finally {
            if (conn != null) {
                try {
                    conn.setAutoCommit(true);
                } catch (SQLException e) {
                    // Ignore
                }
                DBUtil.closeConnection(conn);
            }
        }
        
        // 使用JSON字段快速查询返回
        if ("exam".equals(type)) {
            return getExamById(recordId, userId);
        } else {
            return getPracticeById(recordId, userId);
        }
    }
    
    /**
     * 获取练习记录（使用JSON字段快速查询）
     */
    private static Exam getPracticeById(int id, int userId) throws SQLException {
        Connection conn = DBUtil.getConnection();
        try {
            String sql = "SELECT * FROM practice_records WHERE id = ? AND user_id = ?";
            PreparedStatement stmt = conn.prepareStatement(sql);
            stmt.setInt(1, id);
            stmt.setInt(2, userId);
            
            ResultSet rs = stmt.executeQuery();
            if (rs.next()) {
                return mapResultSetToPractice(rs);
            }
            return null;
        } finally {
            DBUtil.closeConnection(conn);
        }
    }
    
    /**
     * 获取考试结果
     */
    public static Exam getExamResult(int id, int userId) throws SQLException {
        return getExamById(id, userId);
    }

    /**
     * 获取练习结果
     */
    public static Exam getPracticeResult(int id, int userId) throws SQLException {
        return getPracticeById(id, userId);
    }
    
    /**
     * 获取考试历史记录（使用JSON字段快速查询）
     */
    public static List<Exam> getExamHistory(int userId, int page, int pageSize) throws SQLException {
        Connection conn = DBUtil.getConnection();
        try {
            String sql = "SELECT * FROM exam_records WHERE user_id = ? AND submitted_at IS NOT NULL ORDER BY submitted_at DESC LIMIT ? OFFSET ?";
            PreparedStatement stmt = conn.prepareStatement(sql);
            stmt.setInt(1, userId);
            stmt.setInt(2, pageSize);
            stmt.setInt(3, (page - 1) * pageSize);
            
            ResultSet rs = stmt.executeQuery();
            List<Exam> exams = new ArrayList<>();
            while (rs.next()) {
                exams.add(mapResultSetToExamLightweight(rs));
            }
            return exams;
        } finally {
            DBUtil.closeConnection(conn);
        }
    }

    /**
     * 获取练习历史记录（使用JSON字段快速查询）
     */
    public static List<Exam> getPracticeHistory(int userId, int page, int pageSize) throws SQLException {
        Connection conn = DBUtil.getConnection();
        try {
            String sql = "SELECT * FROM practice_records WHERE user_id = ? AND submitted_at IS NOT NULL ORDER BY submitted_at DESC LIMIT ? OFFSET ?";
            PreparedStatement stmt = conn.prepareStatement(sql);
            stmt.setInt(1, userId);
            stmt.setInt(2, pageSize);
            stmt.setInt(3, (page - 1) * pageSize);

            ResultSet rs = stmt.executeQuery();
            List<Exam> practices = new ArrayList<>();
            while (rs.next()) {
                practices.add(mapResultSetToPracticeLightweight(rs));
            }
            return practices;
        } finally {
            DBUtil.closeConnection(conn);
        }
    }
    
    /**
     * 轻量级映射：仅用于列表查询，使用JSON字段快速解析
     */
    private static Exam mapResultSetToExamLightweight(ResultSet rs) throws SQLException {
        try {
            Exam exam = new Exam();
            exam.setId(rs.getInt("id"));
            exam.setUserId(rs.getInt("user_id"));
            exam.setType("exam");
            exam.setScore(rs.getObject("score") != null ? rs.getInt("score") : null);
            exam.setPassed(rs.getBoolean("passed"));
            exam.setCreatedAt(rs.getString("created_at"));
            exam.setSubmittedAt(rs.getString("submitted_at"));
            
            // 解析题目ID列表（从JSON字段）
            String questionsJson = rs.getString("questions");
            List<Question> questions = new ArrayList<>();
            if (questionsJson != null && !questionsJson.isEmpty()) {
                @SuppressWarnings("unchecked")
                List<Object> questionIdsObj = mapper.readValue(questionsJson, List.class);
                for (Object id : questionIdsObj) {
                    if (id instanceof Integer) {
                        Question q = new Question();
                        q.setId((Integer) id);
                        questions.add(q);
                    } else if (id instanceof Number) {
                        Question q = new Question();
                        q.setId(((Number) id).intValue());
                        questions.add(q);
                    }
                }
            }
            exam.setQuestions(questions);
            exam.setAnswers(new HashMap<>()); // 列表查询不需要答案详情
            
            return exam;
        } catch (Exception e) {
            throw new SQLException(e);
        }
    }

    /**
     * 轻量级映射：仅用于练习列表查询，使用JSON字段快速解析
     */
    private static Exam mapResultSetToPracticeLightweight(ResultSet rs) throws SQLException {
        try {
            Exam exam = new Exam();
            exam.setId(rs.getInt("id"));
            exam.setUserId(rs.getInt("user_id"));
            exam.setType("practice");
            exam.setScore(rs.getObject("correct_count") != null ? rs.getInt("correct_count") : null);
            exam.setPassed(false);
            exam.setCreatedAt(rs.getString("created_at"));
            exam.setSubmittedAt(rs.getString("submitted_at"));

            String questionsJson = rs.getString("questions");
            List<Question> questions = new ArrayList<>();
            if (questionsJson != null && !questionsJson.isEmpty()) {
                @SuppressWarnings("unchecked")
                List<Object> questionIdsObj = mapper.readValue(questionsJson, List.class);
                for (Object id : questionIdsObj) {
                    Question q = new Question();
                    if (id instanceof Integer) {
                        q.setId((Integer) id);
                    } else if (id instanceof Number) {
                        q.setId(((Number) id).intValue());
                    } else {
                        continue;
                    }
                    questions.add(q);
                }
            }
            exam.setQuestions(questions);
            exam.setAnswers(new HashMap<>());

            return exam;
        } catch (Exception e) {
            throw new SQLException(e);
        }
    }
    
    /**
     * 完整映射：使用JSON字段快速加载题目和答案
     */
    private static Exam mapResultSetToExam(ResultSet rs) throws SQLException {
        try {
            Exam exam = new Exam();
            exam.setId(rs.getInt("id"));
            exam.setUserId(rs.getInt("user_id"));
            exam.setType("exam");
            exam.setScore(rs.getObject("score") != null ? rs.getInt("score") : null);
            exam.setPassed(rs.getBoolean("passed"));
            exam.setCreatedAt(rs.getString("created_at"));
            exam.setSubmittedAt(rs.getString("submitted_at"));
            
            // 解析题目ID列表（从JSON字段）
            String questionsJson = rs.getString("questions");
            List<Integer> questionIds = new ArrayList<>();
            if (questionsJson != null && !questionsJson.isEmpty()) {
                @SuppressWarnings("unchecked")
                List<Object> questionIdsObj = mapper.readValue(questionsJson, List.class);
                for (Object id : questionIdsObj) {
                    if (id instanceof Integer) {
                        questionIds.add((Integer) id);
                    } else if (id instanceof Number) {
                        questionIds.add(((Number) id).intValue());
                    }
                }
            }
            
            // 加载题目详情
            List<Question> questions = new ArrayList<>();
            for (Integer qId : questionIds) {
                Question q = QuestionDAO.getQuestionById(qId);
                if (q != null) {
                    questions.add(q);
                }
            }
            exam.setQuestions(questions);
            
            // 解析答案（从JSON字段)
            String answersJson = rs.getString("answers");
            Map<Integer, Object> answers = new HashMap<>();
            if (answersJson != null && !answersJson.isEmpty() && !answersJson.equals("{}")) {
                @SuppressWarnings("unchecked")
                Map<String, Object> answersMap = mapper.readValue(answersJson, Map.class);
                for (Map.Entry<String, Object> entry : answersMap.entrySet()) {
                    int questionId = Integer.parseInt(entry.getKey());
                    Object val = entry.getValue();
                    if (val instanceof List) {
                        // convert list elements to Integer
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
                    } else {
                        try {
                            answers.put(questionId, Integer.valueOf(Integer.parseInt(val.toString())));
                        } catch (Exception ex) {
                            // leave as raw string if cannot parse
                            answers.put(questionId, val.toString());
                        }
                    }
                }
            }
            exam.setAnswers(answers);
            
            return exam;
        } catch (Exception e) {
            throw new SQLException(e);
        }
    }
    
    /**
     * 映射练习记录（使用JSON字段快速查询）
     */
    private static Exam mapResultSetToPractice(ResultSet rs) throws SQLException {
        try {
            Exam exam = new Exam();
            exam.setId(rs.getInt("id"));
            exam.setUserId(rs.getInt("user_id"));
            exam.setType("practice");
            exam.setScore(rs.getObject("correct_count") != null ? rs.getInt("correct_count") : null);
            exam.setPassed(false);
            exam.setCreatedAt(rs.getString("created_at"));
            exam.setSubmittedAt(rs.getString("submitted_at"));
            
            // 解析题目ID列表（从JSON字段）
            String questionsJson = rs.getString("questions");
            List<Integer> questionIds = new ArrayList<>();
            if (questionsJson != null && !questionsJson.isEmpty()) {
                @SuppressWarnings("unchecked")
                List<Object> questionIdsObj = mapper.readValue(questionsJson, List.class);
                for (Object id : questionIdsObj) {
                    if (id instanceof Integer) {
                        questionIds.add((Integer) id);
                    } else if (id instanceof Number) {
                        questionIds.add(((Number) id).intValue());
                    }
                }
            }
            
            // 加载题目详情
            List<Question> questions = new ArrayList<>();
            for (Integer qId : questionIds) {
                Question q = QuestionDAO.getQuestionById(qId);
                if (q != null) {
                    questions.add(q);
                }
            }
            exam.setQuestions(questions);
            
            // 解析答案（从JSON字段)
            String answersJson = rs.getString("answers");
            Map<Integer, Object> answers = new HashMap<>();
            if (answersJson != null && !answersJson.isEmpty() && !answersJson.equals("{}")) {
                @SuppressWarnings("unchecked")
                Map<String, Object> answersMap = mapper.readValue(answersJson, Map.class);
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
                    } else {
                        try {
                            answers.put(questionId, Integer.valueOf(Integer.parseInt(val.toString())));
                        } catch (Exception ex) {
                            answers.put(questionId, val.toString());
                        }
                    }
                }
            }
            exam.setAnswers(answers);
            
            return exam;
        } catch (Exception e) {
            throw new SQLException(e);
        }
    }
    
    /**
     * 获取今日考试数量
     */
    public static int getTodayExamsCount() throws SQLException {
        Connection conn = DBUtil.getConnection();
        try {
            String sql = "SELECT COUNT(*) as total FROM exam_records WHERE submitted_at >= CURRENT_DATE() AND submitted_at < DATE_ADD(CURRENT_DATE(), INTERVAL 1 DAY)";
            PreparedStatement stmt = conn.prepareStatement(sql);
            ResultSet rs = stmt.executeQuery();
            if (rs.next()) {
                return rs.getInt("total");
            }
            return 0;
        } finally {
            DBUtil.closeConnection(conn);
        }
    }
    
    /**
     * 获取通过率
     */
    public static double getPassRate() throws SQLException {
        Connection conn = DBUtil.getConnection();
        try {
            String sql = "SELECT COUNT(*) as total, SUM(CASE WHEN passed = 1 THEN 1 ELSE 0 END) as passed FROM exam_records WHERE submitted_at IS NOT NULL";
            PreparedStatement stmt = conn.prepareStatement(sql);
            ResultSet rs = stmt.executeQuery();
            if (rs.next()) {
                int total = rs.getInt("total");
                int passed = rs.getInt("passed");
                if (total > 0) {
                    return (double) passed / total * 100;
                }
            }
            return 0.0;
        } finally {
            DBUtil.closeConnection(conn);
        }
    }
}
