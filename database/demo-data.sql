-- CampusFlow synthetic five-school demo database.
-- Run with the mysql client from the repository root after init-school-databases.sql.
-- Import into empty demonstration schemas before starting the application.
-- These records are generated from the public seed definitions. The fixture password hash
-- serves only to let SeedLogins issue new local test passwords on first startup.
-- Personal data, real database credentials, mail authorization codes and tokens are absent.
SET NAMES utf8mb4;
SET @cf_monday = TIMESTAMPADD(DAY,-MOD(DAYOFWEEK(CURRENT_DATE)+5,7),CURRENT_DATE);
SET @cf_fixture_hash = 'uGeJTcHODJhAAf7PzSV_MA.V0I3Ol19OmaudUt8jbSzbQBenLFuRWJt0-ibtBhcEwA';

-- S1 海岳大学
USE campusflow;
SOURCE src/main/resources/schema.sql;
SOURCE src/main/resources/platform-schema.sql;
START TRANSACTION;

INSERT INTO schools (id,name) VALUES
    ('1', '海岳大学');

INSERT INTO terms (id,name,begins,ends) VALUES
    ('seed-1-term', '海岳大学 · 示例学期', TIMESTAMPADD(DAY,-14,@cf_monday), TIMESTAMPADD(DAY,111,@cf_monday));

INSERT INTO cohorts (id,name,year_label) VALUES
    ('seed-cohort', 'S1 学习一班', '示例年级');

INSERT INTO people (id,kind,code,name,email,cohort) VALUES
    ('seed-1-t-01', 'teacher', 'S1T01', '林文博', 'seed-1-t-01@school-1.campusflow.invalid', ''),
    ('seed-1-t-02', 'teacher', 'S1T02', '林静怡', 'seed-1-t-02@school-1.campusflow.invalid', ''),
    ('seed-1-t-03', 'teacher', 'S1T03', '林志远', 'seed-1-t-03@school-1.campusflow.invalid', ''),
    ('seed-1-t-04', 'teacher', 'S1T04', '林嘉宁', 'seed-1-t-04@school-1.campusflow.invalid', ''),
    ('seed-1-t-05', 'teacher', 'S1T05', '林慧敏', 'seed-1-t-05@school-1.campusflow.invalid', ''),
    ('seed-1-s-01', 'student', 'S1X01', '林晨曦', 'seed-1-s-01@school-1.campusflow.invalid', 'S1 学习一班'),
    ('seed-1-s-02', 'student', 'S1X02', '林思远', 'seed-1-s-02@school-1.campusflow.invalid', 'S1 学习一班'),
    ('seed-1-s-03', 'student', 'S1X03', '林雨桐', 'seed-1-s-03@school-1.campusflow.invalid', 'S1 学习一班'),
    ('seed-1-s-04', 'student', 'S1X04', '林嘉乐', 'seed-1-s-04@school-1.campusflow.invalid', 'S1 学习一班'),
    ('seed-1-s-05', 'student', 'S1X05', '林子涵', 'seed-1-s-05@school-1.campusflow.invalid', 'S1 学习一班'),
    ('seed-1-s-06', 'student', 'S1X06', '林若溪', 'seed-1-s-06@school-1.campusflow.invalid', 'S1 学习一班'),
    ('seed-1-s-07', 'student', 'S1X07', '林明宇', 'seed-1-s-07@school-1.campusflow.invalid', 'S1 学习一班'),
    ('seed-1-s-08', 'student', 'S1X08', '林安琪', 'seed-1-s-08@school-1.campusflow.invalid', 'S1 学习一班'),
    ('seed-1-s-09', 'student', 'S1X09', '林宇轩', 'seed-1-s-09@school-1.campusflow.invalid', 'S1 学习一班'),
    ('seed-1-s-10', 'student', 'S1X10', '林悦然', 'seed-1-s-10@school-1.campusflow.invalid', 'S1 学习一班');

INSERT INTO users (id,email,name,password,role) VALUES
    ('seed-admin', 'admin@school-1.campusflow.invalid', 'admin', @cf_fixture_hash, 'admin'),
    ('u-seed-1-t-01', 'seed-1-t-01@school-1.campusflow.invalid', '林文博', @cf_fixture_hash, 'teacher'),
    ('u-seed-1-t-02', 'seed-1-t-02@school-1.campusflow.invalid', '林静怡', @cf_fixture_hash, 'teacher'),
    ('u-seed-1-t-03', 'seed-1-t-03@school-1.campusflow.invalid', '林志远', @cf_fixture_hash, 'teacher'),
    ('u-seed-1-t-04', 'seed-1-t-04@school-1.campusflow.invalid', '林嘉宁', @cf_fixture_hash, 'teacher'),
    ('u-seed-1-t-05', 'seed-1-t-05@school-1.campusflow.invalid', '林慧敏', @cf_fixture_hash, 'teacher'),
    ('u-seed-1-s-01', 'seed-1-s-01@school-1.campusflow.invalid', '林晨曦', @cf_fixture_hash, 'student'),
    ('u-seed-1-s-02', 'seed-1-s-02@school-1.campusflow.invalid', '林思远', @cf_fixture_hash, 'student'),
    ('u-seed-1-s-03', 'seed-1-s-03@school-1.campusflow.invalid', '林雨桐', @cf_fixture_hash, 'student'),
    ('u-seed-1-s-04', 'seed-1-s-04@school-1.campusflow.invalid', '林嘉乐', @cf_fixture_hash, 'student'),
    ('u-seed-1-s-05', 'seed-1-s-05@school-1.campusflow.invalid', '林子涵', @cf_fixture_hash, 'student'),
    ('u-seed-1-s-06', 'seed-1-s-06@school-1.campusflow.invalid', '林若溪', @cf_fixture_hash, 'student'),
    ('u-seed-1-s-07', 'seed-1-s-07@school-1.campusflow.invalid', '林明宇', @cf_fixture_hash, 'student'),
    ('u-seed-1-s-08', 'seed-1-s-08@school-1.campusflow.invalid', '林安琪', @cf_fixture_hash, 'student'),
    ('u-seed-1-s-09', 'seed-1-s-09@school-1.campusflow.invalid', '林宇轩', @cf_fixture_hash, 'student'),
    ('u-seed-1-s-10', 'seed-1-s-10@school-1.campusflow.invalid', '林悦然', @cf_fixture_hash, 'student');

INSERT INTO courses (id,code,title,description) VALUES
    ('seed-1-course-01', 'S1C01', '高等数学', '预置教学课程'),
    ('seed-1-course-02', 'S1C02', '大学英语', '预置教学课程'),
    ('seed-1-course-03', 'S1C03', '计算机基础', '预置教学课程'),
    ('seed-1-course-04', 'S1C04', '学术写作', '预置教学课程'),
    ('seed-1-course-05', 'S1C05', '大学物理', '预置教学课程');

INSERT INTO classrooms (id,name,location) VALUES
    ('seed-room-01', '教学楼 201 室', '教学楼二层'),
    ('seed-room-02', '教学楼 202 室', '教学楼二层'),
    ('seed-room-03', '教学楼 203 室', '教学楼二层'),
    ('seed-room-04', '教学楼 204 室', '教学楼二层'),
    ('seed-room-05', '教学楼 205 室', '教学楼二层');

INSERT INTO sections (id,course_id,term_id,code,teacher_id,cohort,weekday,starts,finishes,room) VALUES
    ('seed-1-section-01', 'seed-1-course-01', 'seed-1-term', 'S1J01', 'seed-1-t-01', 'S1 学习一班', 1, '09:00:00', '10:30:00', '教学楼 201 室'),
    ('seed-1-section-02', 'seed-1-course-02', 'seed-1-term', 'S1J02', 'seed-1-t-02', 'S1 学习一班', 2, '14:00:00', '15:30:00', '教学楼 202 室'),
    ('seed-1-section-03', 'seed-1-course-03', 'seed-1-term', 'S1J03', 'seed-1-t-03', 'S1 学习一班', 3, '09:00:00', '10:30:00', '教学楼 203 室'),
    ('seed-1-section-04', 'seed-1-course-04', 'seed-1-term', 'S1J04', 'seed-1-t-04', 'S1 学习一班', 4, '14:00:00', '15:30:00', '教学楼 204 室'),
    ('seed-1-section-05', 'seed-1-course-05', 'seed-1-term', 'S1J05', 'seed-1-t-05', 'S1 学习一班', 5, '09:00:00', '10:30:00', '教学楼 205 室');

INSERT INTO enrollments (section_id,student_id) VALUES
    ('seed-1-section-01', 'seed-1-s-01'),
    ('seed-1-section-02', 'seed-1-s-01'),
    ('seed-1-section-03', 'seed-1-s-01'),
    ('seed-1-section-02', 'seed-1-s-02'),
    ('seed-1-section-03', 'seed-1-s-02'),
    ('seed-1-section-04', 'seed-1-s-02'),
    ('seed-1-section-03', 'seed-1-s-03'),
    ('seed-1-section-04', 'seed-1-s-03'),
    ('seed-1-section-05', 'seed-1-s-03'),
    ('seed-1-section-04', 'seed-1-s-04'),
    ('seed-1-section-05', 'seed-1-s-04'),
    ('seed-1-section-01', 'seed-1-s-04'),
    ('seed-1-section-05', 'seed-1-s-05'),
    ('seed-1-section-01', 'seed-1-s-05'),
    ('seed-1-section-02', 'seed-1-s-05'),
    ('seed-1-section-01', 'seed-1-s-06'),
    ('seed-1-section-02', 'seed-1-s-06'),
    ('seed-1-section-03', 'seed-1-s-06'),
    ('seed-1-section-02', 'seed-1-s-07'),
    ('seed-1-section-03', 'seed-1-s-07'),
    ('seed-1-section-04', 'seed-1-s-07'),
    ('seed-1-section-03', 'seed-1-s-08'),
    ('seed-1-section-04', 'seed-1-s-08'),
    ('seed-1-section-05', 'seed-1-s-08'),
    ('seed-1-section-04', 'seed-1-s-09'),
    ('seed-1-section-05', 'seed-1-s-09'),
    ('seed-1-section-01', 'seed-1-s-09'),
    ('seed-1-section-05', 'seed-1-s-10'),
    ('seed-1-section-01', 'seed-1-s-10'),
    ('seed-1-section-02', 'seed-1-s-10');

INSERT INTO lessons (id,section_id,title,held_on,agenda) VALUES
    ('seed-1-lesson-01', 'seed-1-section-01', '高等数学 · 课程导学', TIMESTAMPADD(DAY,7,@cf_monday), '教学计划与课程概览'),
    ('seed-1-lesson-02', 'seed-1-section-02', '大学英语 · 课程导学', TIMESTAMPADD(DAY,8,@cf_monday), '教学计划与课程概览'),
    ('seed-1-lesson-03', 'seed-1-section-03', '计算机基础 · 课程导学', TIMESTAMPADD(DAY,9,@cf_monday), '教学计划与课程概览'),
    ('seed-1-lesson-04', 'seed-1-section-04', '学术写作 · 课程导学', TIMESTAMPADD(DAY,10,@cf_monday), '教学计划与课程概览'),
    ('seed-1-lesson-05', 'seed-1-section-05', '大学物理 · 课程导学', TIMESTAMPADD(DAY,11,@cf_monday), '教学计划与课程概览');

INSERT INTO app_settings (name,setting_value) VALUES
    ('current_term', 'seed-1-term'),
    ('school_seed_v1', '1');

COMMIT;

-- S2 青岚大学
USE campusflow_school_2;
SOURCE src/main/resources/schema.sql;
START TRANSACTION;

INSERT INTO schools (id,name) VALUES
    ('2', '青岚大学');

INSERT INTO terms (id,name,begins,ends) VALUES
    ('seed-2-term', '青岚大学 · 示例学期', TIMESTAMPADD(DAY,-14,@cf_monday), TIMESTAMPADD(DAY,111,@cf_monday));

INSERT INTO cohorts (id,name,year_label) VALUES
    ('seed-cohort', 'S2 学习一班', '示例年级');

INSERT INTO people (id,kind,code,name,email,cohort) VALUES
    ('seed-2-t-01', 'teacher', 'S2T01', '陈文博', 'seed-2-t-01@school-2.campusflow.invalid', ''),
    ('seed-2-t-02', 'teacher', 'S2T02', '陈静怡', 'seed-2-t-02@school-2.campusflow.invalid', ''),
    ('seed-2-t-03', 'teacher', 'S2T03', '陈志远', 'seed-2-t-03@school-2.campusflow.invalid', ''),
    ('seed-2-t-04', 'teacher', 'S2T04', '陈嘉宁', 'seed-2-t-04@school-2.campusflow.invalid', ''),
    ('seed-2-t-05', 'teacher', 'S2T05', '陈慧敏', 'seed-2-t-05@school-2.campusflow.invalid', ''),
    ('seed-2-s-01', 'student', 'S2X01', '陈晨曦', 'seed-2-s-01@school-2.campusflow.invalid', 'S2 学习一班'),
    ('seed-2-s-02', 'student', 'S2X02', '陈思远', 'seed-2-s-02@school-2.campusflow.invalid', 'S2 学习一班'),
    ('seed-2-s-03', 'student', 'S2X03', '陈雨桐', 'seed-2-s-03@school-2.campusflow.invalid', 'S2 学习一班'),
    ('seed-2-s-04', 'student', 'S2X04', '陈嘉乐', 'seed-2-s-04@school-2.campusflow.invalid', 'S2 学习一班'),
    ('seed-2-s-05', 'student', 'S2X05', '陈子涵', 'seed-2-s-05@school-2.campusflow.invalid', 'S2 学习一班'),
    ('seed-2-s-06', 'student', 'S2X06', '陈若溪', 'seed-2-s-06@school-2.campusflow.invalid', 'S2 学习一班'),
    ('seed-2-s-07', 'student', 'S2X07', '陈明宇', 'seed-2-s-07@school-2.campusflow.invalid', 'S2 学习一班'),
    ('seed-2-s-08', 'student', 'S2X08', '陈安琪', 'seed-2-s-08@school-2.campusflow.invalid', 'S2 学习一班'),
    ('seed-2-s-09', 'student', 'S2X09', '陈宇轩', 'seed-2-s-09@school-2.campusflow.invalid', 'S2 学习一班'),
    ('seed-2-s-10', 'student', 'S2X10', '陈悦然', 'seed-2-s-10@school-2.campusflow.invalid', 'S2 学习一班');

INSERT INTO users (id,email,name,password,role) VALUES
    ('seed-admin', 'admin@school-2.campusflow.invalid', 'admin', @cf_fixture_hash, 'admin'),
    ('u-seed-2-t-01', 'seed-2-t-01@school-2.campusflow.invalid', '陈文博', @cf_fixture_hash, 'teacher'),
    ('u-seed-2-t-02', 'seed-2-t-02@school-2.campusflow.invalid', '陈静怡', @cf_fixture_hash, 'teacher'),
    ('u-seed-2-t-03', 'seed-2-t-03@school-2.campusflow.invalid', '陈志远', @cf_fixture_hash, 'teacher'),
    ('u-seed-2-t-04', 'seed-2-t-04@school-2.campusflow.invalid', '陈嘉宁', @cf_fixture_hash, 'teacher'),
    ('u-seed-2-t-05', 'seed-2-t-05@school-2.campusflow.invalid', '陈慧敏', @cf_fixture_hash, 'teacher'),
    ('u-seed-2-s-01', 'seed-2-s-01@school-2.campusflow.invalid', '陈晨曦', @cf_fixture_hash, 'student'),
    ('u-seed-2-s-02', 'seed-2-s-02@school-2.campusflow.invalid', '陈思远', @cf_fixture_hash, 'student'),
    ('u-seed-2-s-03', 'seed-2-s-03@school-2.campusflow.invalid', '陈雨桐', @cf_fixture_hash, 'student'),
    ('u-seed-2-s-04', 'seed-2-s-04@school-2.campusflow.invalid', '陈嘉乐', @cf_fixture_hash, 'student'),
    ('u-seed-2-s-05', 'seed-2-s-05@school-2.campusflow.invalid', '陈子涵', @cf_fixture_hash, 'student'),
    ('u-seed-2-s-06', 'seed-2-s-06@school-2.campusflow.invalid', '陈若溪', @cf_fixture_hash, 'student'),
    ('u-seed-2-s-07', 'seed-2-s-07@school-2.campusflow.invalid', '陈明宇', @cf_fixture_hash, 'student'),
    ('u-seed-2-s-08', 'seed-2-s-08@school-2.campusflow.invalid', '陈安琪', @cf_fixture_hash, 'student'),
    ('u-seed-2-s-09', 'seed-2-s-09@school-2.campusflow.invalid', '陈宇轩', @cf_fixture_hash, 'student'),
    ('u-seed-2-s-10', 'seed-2-s-10@school-2.campusflow.invalid', '陈悦然', @cf_fixture_hash, 'student');

INSERT INTO courses (id,code,title,description) VALUES
    ('seed-2-course-01', 'S2C01', '高等数学', '预置教学课程'),
    ('seed-2-course-02', 'S2C02', '大学英语', '预置教学课程'),
    ('seed-2-course-03', 'S2C03', '计算机基础', '预置教学课程'),
    ('seed-2-course-04', 'S2C04', '学术写作', '预置教学课程'),
    ('seed-2-course-05', 'S2C05', '大学物理', '预置教学课程');

INSERT INTO classrooms (id,name,location) VALUES
    ('seed-room-01', '教学楼 201 室', '教学楼二层'),
    ('seed-room-02', '教学楼 202 室', '教学楼二层'),
    ('seed-room-03', '教学楼 203 室', '教学楼二层'),
    ('seed-room-04', '教学楼 204 室', '教学楼二层'),
    ('seed-room-05', '教学楼 205 室', '教学楼二层');

INSERT INTO sections (id,course_id,term_id,code,teacher_id,cohort,weekday,starts,finishes,room) VALUES
    ('seed-2-section-01', 'seed-2-course-01', 'seed-2-term', 'S2J01', 'seed-2-t-01', 'S2 学习一班', 1, '09:00:00', '10:30:00', '教学楼 201 室'),
    ('seed-2-section-02', 'seed-2-course-02', 'seed-2-term', 'S2J02', 'seed-2-t-02', 'S2 学习一班', 2, '14:00:00', '15:30:00', '教学楼 202 室'),
    ('seed-2-section-03', 'seed-2-course-03', 'seed-2-term', 'S2J03', 'seed-2-t-03', 'S2 学习一班', 3, '09:00:00', '10:30:00', '教学楼 203 室'),
    ('seed-2-section-04', 'seed-2-course-04', 'seed-2-term', 'S2J04', 'seed-2-t-04', 'S2 学习一班', 4, '14:00:00', '15:30:00', '教学楼 204 室'),
    ('seed-2-section-05', 'seed-2-course-05', 'seed-2-term', 'S2J05', 'seed-2-t-05', 'S2 学习一班', 5, '09:00:00', '10:30:00', '教学楼 205 室');

INSERT INTO enrollments (section_id,student_id) VALUES
    ('seed-2-section-01', 'seed-2-s-01'),
    ('seed-2-section-02', 'seed-2-s-01'),
    ('seed-2-section-03', 'seed-2-s-01'),
    ('seed-2-section-02', 'seed-2-s-02'),
    ('seed-2-section-03', 'seed-2-s-02'),
    ('seed-2-section-04', 'seed-2-s-02'),
    ('seed-2-section-03', 'seed-2-s-03'),
    ('seed-2-section-04', 'seed-2-s-03'),
    ('seed-2-section-05', 'seed-2-s-03'),
    ('seed-2-section-04', 'seed-2-s-04'),
    ('seed-2-section-05', 'seed-2-s-04'),
    ('seed-2-section-01', 'seed-2-s-04'),
    ('seed-2-section-05', 'seed-2-s-05'),
    ('seed-2-section-01', 'seed-2-s-05'),
    ('seed-2-section-02', 'seed-2-s-05'),
    ('seed-2-section-01', 'seed-2-s-06'),
    ('seed-2-section-02', 'seed-2-s-06'),
    ('seed-2-section-03', 'seed-2-s-06'),
    ('seed-2-section-02', 'seed-2-s-07'),
    ('seed-2-section-03', 'seed-2-s-07'),
    ('seed-2-section-04', 'seed-2-s-07'),
    ('seed-2-section-03', 'seed-2-s-08'),
    ('seed-2-section-04', 'seed-2-s-08'),
    ('seed-2-section-05', 'seed-2-s-08'),
    ('seed-2-section-04', 'seed-2-s-09'),
    ('seed-2-section-05', 'seed-2-s-09'),
    ('seed-2-section-01', 'seed-2-s-09'),
    ('seed-2-section-05', 'seed-2-s-10'),
    ('seed-2-section-01', 'seed-2-s-10'),
    ('seed-2-section-02', 'seed-2-s-10');

INSERT INTO lessons (id,section_id,title,held_on,agenda) VALUES
    ('seed-2-lesson-01', 'seed-2-section-01', '高等数学 · 课程导学', TIMESTAMPADD(DAY,7,@cf_monday), '教学计划与课程概览'),
    ('seed-2-lesson-02', 'seed-2-section-02', '大学英语 · 课程导学', TIMESTAMPADD(DAY,8,@cf_monday), '教学计划与课程概览'),
    ('seed-2-lesson-03', 'seed-2-section-03', '计算机基础 · 课程导学', TIMESTAMPADD(DAY,9,@cf_monday), '教学计划与课程概览'),
    ('seed-2-lesson-04', 'seed-2-section-04', '学术写作 · 课程导学', TIMESTAMPADD(DAY,10,@cf_monday), '教学计划与课程概览'),
    ('seed-2-lesson-05', 'seed-2-section-05', '大学物理 · 课程导学', TIMESTAMPADD(DAY,11,@cf_monday), '教学计划与课程概览');

INSERT INTO app_settings (name,setting_value) VALUES
    ('current_term', 'seed-2-term'),
    ('school_seed_v1', '2');

COMMIT;

-- S3 云川理工大学
USE campusflow_school_3;
SOURCE src/main/resources/schema.sql;
START TRANSACTION;

INSERT INTO schools (id,name) VALUES
    ('3', '云川理工大学');

INSERT INTO terms (id,name,begins,ends) VALUES
    ('seed-3-term', '云川理工大学 · 示例学期', TIMESTAMPADD(DAY,-14,@cf_monday), TIMESTAMPADD(DAY,111,@cf_monday));

INSERT INTO cohorts (id,name,year_label) VALUES
    ('seed-cohort', 'S3 学习一班', '示例年级');

INSERT INTO people (id,kind,code,name,email,cohort) VALUES
    ('seed-3-t-01', 'teacher', 'S3T01', '周文博', 'seed-3-t-01@school-3.campusflow.invalid', ''),
    ('seed-3-t-02', 'teacher', 'S3T02', '周静怡', 'seed-3-t-02@school-3.campusflow.invalid', ''),
    ('seed-3-t-03', 'teacher', 'S3T03', '周志远', 'seed-3-t-03@school-3.campusflow.invalid', ''),
    ('seed-3-t-04', 'teacher', 'S3T04', '周嘉宁', 'seed-3-t-04@school-3.campusflow.invalid', ''),
    ('seed-3-t-05', 'teacher', 'S3T05', '周慧敏', 'seed-3-t-05@school-3.campusflow.invalid', ''),
    ('seed-3-s-01', 'student', 'S3X01', '周晨曦', 'seed-3-s-01@school-3.campusflow.invalid', 'S3 学习一班'),
    ('seed-3-s-02', 'student', 'S3X02', '周思远', 'seed-3-s-02@school-3.campusflow.invalid', 'S3 学习一班'),
    ('seed-3-s-03', 'student', 'S3X03', '周雨桐', 'seed-3-s-03@school-3.campusflow.invalid', 'S3 学习一班'),
    ('seed-3-s-04', 'student', 'S3X04', '周嘉乐', 'seed-3-s-04@school-3.campusflow.invalid', 'S3 学习一班'),
    ('seed-3-s-05', 'student', 'S3X05', '周子涵', 'seed-3-s-05@school-3.campusflow.invalid', 'S3 学习一班'),
    ('seed-3-s-06', 'student', 'S3X06', '周若溪', 'seed-3-s-06@school-3.campusflow.invalid', 'S3 学习一班'),
    ('seed-3-s-07', 'student', 'S3X07', '周明宇', 'seed-3-s-07@school-3.campusflow.invalid', 'S3 学习一班'),
    ('seed-3-s-08', 'student', 'S3X08', '周安琪', 'seed-3-s-08@school-3.campusflow.invalid', 'S3 学习一班'),
    ('seed-3-s-09', 'student', 'S3X09', '周宇轩', 'seed-3-s-09@school-3.campusflow.invalid', 'S3 学习一班'),
    ('seed-3-s-10', 'student', 'S3X10', '周悦然', 'seed-3-s-10@school-3.campusflow.invalid', 'S3 学习一班');

INSERT INTO users (id,email,name,password,role) VALUES
    ('seed-admin', 'admin@school-3.campusflow.invalid', 'admin', @cf_fixture_hash, 'admin'),
    ('u-seed-3-t-01', 'seed-3-t-01@school-3.campusflow.invalid', '周文博', @cf_fixture_hash, 'teacher'),
    ('u-seed-3-t-02', 'seed-3-t-02@school-3.campusflow.invalid', '周静怡', @cf_fixture_hash, 'teacher'),
    ('u-seed-3-t-03', 'seed-3-t-03@school-3.campusflow.invalid', '周志远', @cf_fixture_hash, 'teacher'),
    ('u-seed-3-t-04', 'seed-3-t-04@school-3.campusflow.invalid', '周嘉宁', @cf_fixture_hash, 'teacher'),
    ('u-seed-3-t-05', 'seed-3-t-05@school-3.campusflow.invalid', '周慧敏', @cf_fixture_hash, 'teacher'),
    ('u-seed-3-s-01', 'seed-3-s-01@school-3.campusflow.invalid', '周晨曦', @cf_fixture_hash, 'student'),
    ('u-seed-3-s-02', 'seed-3-s-02@school-3.campusflow.invalid', '周思远', @cf_fixture_hash, 'student'),
    ('u-seed-3-s-03', 'seed-3-s-03@school-3.campusflow.invalid', '周雨桐', @cf_fixture_hash, 'student'),
    ('u-seed-3-s-04', 'seed-3-s-04@school-3.campusflow.invalid', '周嘉乐', @cf_fixture_hash, 'student'),
    ('u-seed-3-s-05', 'seed-3-s-05@school-3.campusflow.invalid', '周子涵', @cf_fixture_hash, 'student'),
    ('u-seed-3-s-06', 'seed-3-s-06@school-3.campusflow.invalid', '周若溪', @cf_fixture_hash, 'student'),
    ('u-seed-3-s-07', 'seed-3-s-07@school-3.campusflow.invalid', '周明宇', @cf_fixture_hash, 'student'),
    ('u-seed-3-s-08', 'seed-3-s-08@school-3.campusflow.invalid', '周安琪', @cf_fixture_hash, 'student'),
    ('u-seed-3-s-09', 'seed-3-s-09@school-3.campusflow.invalid', '周宇轩', @cf_fixture_hash, 'student'),
    ('u-seed-3-s-10', 'seed-3-s-10@school-3.campusflow.invalid', '周悦然', @cf_fixture_hash, 'student');

INSERT INTO courses (id,code,title,description) VALUES
    ('seed-3-course-01', 'S3C01', '高等数学', '预置教学课程'),
    ('seed-3-course-02', 'S3C02', '大学英语', '预置教学课程'),
    ('seed-3-course-03', 'S3C03', '计算机基础', '预置教学课程'),
    ('seed-3-course-04', 'S3C04', '学术写作', '预置教学课程'),
    ('seed-3-course-05', 'S3C05', '大学物理', '预置教学课程');

INSERT INTO classrooms (id,name,location) VALUES
    ('seed-room-01', '教学楼 201 室', '教学楼二层'),
    ('seed-room-02', '教学楼 202 室', '教学楼二层'),
    ('seed-room-03', '教学楼 203 室', '教学楼二层'),
    ('seed-room-04', '教学楼 204 室', '教学楼二层'),
    ('seed-room-05', '教学楼 205 室', '教学楼二层');

INSERT INTO sections (id,course_id,term_id,code,teacher_id,cohort,weekday,starts,finishes,room) VALUES
    ('seed-3-section-01', 'seed-3-course-01', 'seed-3-term', 'S3J01', 'seed-3-t-01', 'S3 学习一班', 1, '09:00:00', '10:30:00', '教学楼 201 室'),
    ('seed-3-section-02', 'seed-3-course-02', 'seed-3-term', 'S3J02', 'seed-3-t-02', 'S3 学习一班', 2, '14:00:00', '15:30:00', '教学楼 202 室'),
    ('seed-3-section-03', 'seed-3-course-03', 'seed-3-term', 'S3J03', 'seed-3-t-03', 'S3 学习一班', 3, '09:00:00', '10:30:00', '教学楼 203 室'),
    ('seed-3-section-04', 'seed-3-course-04', 'seed-3-term', 'S3J04', 'seed-3-t-04', 'S3 学习一班', 4, '14:00:00', '15:30:00', '教学楼 204 室'),
    ('seed-3-section-05', 'seed-3-course-05', 'seed-3-term', 'S3J05', 'seed-3-t-05', 'S3 学习一班', 5, '09:00:00', '10:30:00', '教学楼 205 室');

INSERT INTO enrollments (section_id,student_id) VALUES
    ('seed-3-section-01', 'seed-3-s-01'),
    ('seed-3-section-02', 'seed-3-s-01'),
    ('seed-3-section-03', 'seed-3-s-01'),
    ('seed-3-section-02', 'seed-3-s-02'),
    ('seed-3-section-03', 'seed-3-s-02'),
    ('seed-3-section-04', 'seed-3-s-02'),
    ('seed-3-section-03', 'seed-3-s-03'),
    ('seed-3-section-04', 'seed-3-s-03'),
    ('seed-3-section-05', 'seed-3-s-03'),
    ('seed-3-section-04', 'seed-3-s-04'),
    ('seed-3-section-05', 'seed-3-s-04'),
    ('seed-3-section-01', 'seed-3-s-04'),
    ('seed-3-section-05', 'seed-3-s-05'),
    ('seed-3-section-01', 'seed-3-s-05'),
    ('seed-3-section-02', 'seed-3-s-05'),
    ('seed-3-section-01', 'seed-3-s-06'),
    ('seed-3-section-02', 'seed-3-s-06'),
    ('seed-3-section-03', 'seed-3-s-06'),
    ('seed-3-section-02', 'seed-3-s-07'),
    ('seed-3-section-03', 'seed-3-s-07'),
    ('seed-3-section-04', 'seed-3-s-07'),
    ('seed-3-section-03', 'seed-3-s-08'),
    ('seed-3-section-04', 'seed-3-s-08'),
    ('seed-3-section-05', 'seed-3-s-08'),
    ('seed-3-section-04', 'seed-3-s-09'),
    ('seed-3-section-05', 'seed-3-s-09'),
    ('seed-3-section-01', 'seed-3-s-09'),
    ('seed-3-section-05', 'seed-3-s-10'),
    ('seed-3-section-01', 'seed-3-s-10'),
    ('seed-3-section-02', 'seed-3-s-10');

INSERT INTO lessons (id,section_id,title,held_on,agenda) VALUES
    ('seed-3-lesson-01', 'seed-3-section-01', '高等数学 · 课程导学', TIMESTAMPADD(DAY,7,@cf_monday), '教学计划与课程概览'),
    ('seed-3-lesson-02', 'seed-3-section-02', '大学英语 · 课程导学', TIMESTAMPADD(DAY,8,@cf_monday), '教学计划与课程概览'),
    ('seed-3-lesson-03', 'seed-3-section-03', '计算机基础 · 课程导学', TIMESTAMPADD(DAY,9,@cf_monday), '教学计划与课程概览'),
    ('seed-3-lesson-04', 'seed-3-section-04', '学术写作 · 课程导学', TIMESTAMPADD(DAY,10,@cf_monday), '教学计划与课程概览'),
    ('seed-3-lesson-05', 'seed-3-section-05', '大学物理 · 课程导学', TIMESTAMPADD(DAY,11,@cf_monday), '教学计划与课程概览');

INSERT INTO app_settings (name,setting_value) VALUES
    ('current_term', 'seed-3-term'),
    ('school_seed_v1', '3');

COMMIT;

-- S4 明川学院
USE campusflow_school_4;
SOURCE src/main/resources/schema.sql;
START TRANSACTION;

INSERT INTO schools (id,name) VALUES
    ('4', '明川学院');

INSERT INTO terms (id,name,begins,ends) VALUES
    ('seed-4-term', '明川学院 · 示例学期', TIMESTAMPADD(DAY,-14,@cf_monday), TIMESTAMPADD(DAY,111,@cf_monday));

INSERT INTO cohorts (id,name,year_label) VALUES
    ('seed-cohort', 'S4 学习一班', '示例年级');

INSERT INTO people (id,kind,code,name,email,cohort) VALUES
    ('seed-4-t-01', 'teacher', 'S4T01', '许文博', 'seed-4-t-01@school-4.campusflow.invalid', ''),
    ('seed-4-t-02', 'teacher', 'S4T02', '许静怡', 'seed-4-t-02@school-4.campusflow.invalid', ''),
    ('seed-4-t-03', 'teacher', 'S4T03', '许志远', 'seed-4-t-03@school-4.campusflow.invalid', ''),
    ('seed-4-t-04', 'teacher', 'S4T04', '许嘉宁', 'seed-4-t-04@school-4.campusflow.invalid', ''),
    ('seed-4-t-05', 'teacher', 'S4T05', '许慧敏', 'seed-4-t-05@school-4.campusflow.invalid', ''),
    ('seed-4-s-01', 'student', 'S4X01', '许晨曦', 'seed-4-s-01@school-4.campusflow.invalid', 'S4 学习一班'),
    ('seed-4-s-02', 'student', 'S4X02', '许思远', 'seed-4-s-02@school-4.campusflow.invalid', 'S4 学习一班'),
    ('seed-4-s-03', 'student', 'S4X03', '许雨桐', 'seed-4-s-03@school-4.campusflow.invalid', 'S4 学习一班'),
    ('seed-4-s-04', 'student', 'S4X04', '许嘉乐', 'seed-4-s-04@school-4.campusflow.invalid', 'S4 学习一班'),
    ('seed-4-s-05', 'student', 'S4X05', '许子涵', 'seed-4-s-05@school-4.campusflow.invalid', 'S4 学习一班'),
    ('seed-4-s-06', 'student', 'S4X06', '许若溪', 'seed-4-s-06@school-4.campusflow.invalid', 'S4 学习一班'),
    ('seed-4-s-07', 'student', 'S4X07', '许明宇', 'seed-4-s-07@school-4.campusflow.invalid', 'S4 学习一班'),
    ('seed-4-s-08', 'student', 'S4X08', '许安琪', 'seed-4-s-08@school-4.campusflow.invalid', 'S4 学习一班'),
    ('seed-4-s-09', 'student', 'S4X09', '许宇轩', 'seed-4-s-09@school-4.campusflow.invalid', 'S4 学习一班'),
    ('seed-4-s-10', 'student', 'S4X10', '许悦然', 'seed-4-s-10@school-4.campusflow.invalid', 'S4 学习一班');

INSERT INTO users (id,email,name,password,role) VALUES
    ('seed-admin', 'admin@school-4.campusflow.invalid', 'admin', @cf_fixture_hash, 'admin'),
    ('u-seed-4-t-01', 'seed-4-t-01@school-4.campusflow.invalid', '许文博', @cf_fixture_hash, 'teacher'),
    ('u-seed-4-t-02', 'seed-4-t-02@school-4.campusflow.invalid', '许静怡', @cf_fixture_hash, 'teacher'),
    ('u-seed-4-t-03', 'seed-4-t-03@school-4.campusflow.invalid', '许志远', @cf_fixture_hash, 'teacher'),
    ('u-seed-4-t-04', 'seed-4-t-04@school-4.campusflow.invalid', '许嘉宁', @cf_fixture_hash, 'teacher'),
    ('u-seed-4-t-05', 'seed-4-t-05@school-4.campusflow.invalid', '许慧敏', @cf_fixture_hash, 'teacher'),
    ('u-seed-4-s-01', 'seed-4-s-01@school-4.campusflow.invalid', '许晨曦', @cf_fixture_hash, 'student'),
    ('u-seed-4-s-02', 'seed-4-s-02@school-4.campusflow.invalid', '许思远', @cf_fixture_hash, 'student'),
    ('u-seed-4-s-03', 'seed-4-s-03@school-4.campusflow.invalid', '许雨桐', @cf_fixture_hash, 'student'),
    ('u-seed-4-s-04', 'seed-4-s-04@school-4.campusflow.invalid', '许嘉乐', @cf_fixture_hash, 'student'),
    ('u-seed-4-s-05', 'seed-4-s-05@school-4.campusflow.invalid', '许子涵', @cf_fixture_hash, 'student'),
    ('u-seed-4-s-06', 'seed-4-s-06@school-4.campusflow.invalid', '许若溪', @cf_fixture_hash, 'student'),
    ('u-seed-4-s-07', 'seed-4-s-07@school-4.campusflow.invalid', '许明宇', @cf_fixture_hash, 'student'),
    ('u-seed-4-s-08', 'seed-4-s-08@school-4.campusflow.invalid', '许安琪', @cf_fixture_hash, 'student'),
    ('u-seed-4-s-09', 'seed-4-s-09@school-4.campusflow.invalid', '许宇轩', @cf_fixture_hash, 'student'),
    ('u-seed-4-s-10', 'seed-4-s-10@school-4.campusflow.invalid', '许悦然', @cf_fixture_hash, 'student');

INSERT INTO courses (id,code,title,description) VALUES
    ('seed-4-course-01', 'S4C01', '高等数学', '预置教学课程'),
    ('seed-4-course-02', 'S4C02', '大学英语', '预置教学课程'),
    ('seed-4-course-03', 'S4C03', '计算机基础', '预置教学课程'),
    ('seed-4-course-04', 'S4C04', '学术写作', '预置教学课程'),
    ('seed-4-course-05', 'S4C05', '大学物理', '预置教学课程');

INSERT INTO classrooms (id,name,location) VALUES
    ('seed-room-01', '教学楼 201 室', '教学楼二层'),
    ('seed-room-02', '教学楼 202 室', '教学楼二层'),
    ('seed-room-03', '教学楼 203 室', '教学楼二层'),
    ('seed-room-04', '教学楼 204 室', '教学楼二层'),
    ('seed-room-05', '教学楼 205 室', '教学楼二层');

INSERT INTO sections (id,course_id,term_id,code,teacher_id,cohort,weekday,starts,finishes,room) VALUES
    ('seed-4-section-01', 'seed-4-course-01', 'seed-4-term', 'S4J01', 'seed-4-t-01', 'S4 学习一班', 1, '09:00:00', '10:30:00', '教学楼 201 室'),
    ('seed-4-section-02', 'seed-4-course-02', 'seed-4-term', 'S4J02', 'seed-4-t-02', 'S4 学习一班', 2, '14:00:00', '15:30:00', '教学楼 202 室'),
    ('seed-4-section-03', 'seed-4-course-03', 'seed-4-term', 'S4J03', 'seed-4-t-03', 'S4 学习一班', 3, '09:00:00', '10:30:00', '教学楼 203 室'),
    ('seed-4-section-04', 'seed-4-course-04', 'seed-4-term', 'S4J04', 'seed-4-t-04', 'S4 学习一班', 4, '14:00:00', '15:30:00', '教学楼 204 室'),
    ('seed-4-section-05', 'seed-4-course-05', 'seed-4-term', 'S4J05', 'seed-4-t-05', 'S4 学习一班', 5, '09:00:00', '10:30:00', '教学楼 205 室');

INSERT INTO enrollments (section_id,student_id) VALUES
    ('seed-4-section-01', 'seed-4-s-01'),
    ('seed-4-section-02', 'seed-4-s-01'),
    ('seed-4-section-03', 'seed-4-s-01'),
    ('seed-4-section-02', 'seed-4-s-02'),
    ('seed-4-section-03', 'seed-4-s-02'),
    ('seed-4-section-04', 'seed-4-s-02'),
    ('seed-4-section-03', 'seed-4-s-03'),
    ('seed-4-section-04', 'seed-4-s-03'),
    ('seed-4-section-05', 'seed-4-s-03'),
    ('seed-4-section-04', 'seed-4-s-04'),
    ('seed-4-section-05', 'seed-4-s-04'),
    ('seed-4-section-01', 'seed-4-s-04'),
    ('seed-4-section-05', 'seed-4-s-05'),
    ('seed-4-section-01', 'seed-4-s-05'),
    ('seed-4-section-02', 'seed-4-s-05'),
    ('seed-4-section-01', 'seed-4-s-06'),
    ('seed-4-section-02', 'seed-4-s-06'),
    ('seed-4-section-03', 'seed-4-s-06'),
    ('seed-4-section-02', 'seed-4-s-07'),
    ('seed-4-section-03', 'seed-4-s-07'),
    ('seed-4-section-04', 'seed-4-s-07'),
    ('seed-4-section-03', 'seed-4-s-08'),
    ('seed-4-section-04', 'seed-4-s-08'),
    ('seed-4-section-05', 'seed-4-s-08'),
    ('seed-4-section-04', 'seed-4-s-09'),
    ('seed-4-section-05', 'seed-4-s-09'),
    ('seed-4-section-01', 'seed-4-s-09'),
    ('seed-4-section-05', 'seed-4-s-10'),
    ('seed-4-section-01', 'seed-4-s-10'),
    ('seed-4-section-02', 'seed-4-s-10');

INSERT INTO lessons (id,section_id,title,held_on,agenda) VALUES
    ('seed-4-lesson-01', 'seed-4-section-01', '高等数学 · 课程导学', TIMESTAMPADD(DAY,7,@cf_monday), '教学计划与课程概览'),
    ('seed-4-lesson-02', 'seed-4-section-02', '大学英语 · 课程导学', TIMESTAMPADD(DAY,8,@cf_monday), '教学计划与课程概览'),
    ('seed-4-lesson-03', 'seed-4-section-03', '计算机基础 · 课程导学', TIMESTAMPADD(DAY,9,@cf_monday), '教学计划与课程概览'),
    ('seed-4-lesson-04', 'seed-4-section-04', '学术写作 · 课程导学', TIMESTAMPADD(DAY,10,@cf_monday), '教学计划与课程概览'),
    ('seed-4-lesson-05', 'seed-4-section-05', '大学物理 · 课程导学', TIMESTAMPADD(DAY,11,@cf_monday), '教学计划与课程概览');

INSERT INTO app_settings (name,setting_value) VALUES
    ('current_term', 'seed-4-term'),
    ('school_seed_v1', '4');

COMMIT;

-- S5 星海师范大学
USE campusflow_school_5;
SOURCE src/main/resources/schema.sql;
START TRANSACTION;

INSERT INTO schools (id,name) VALUES
    ('5', '星海师范大学');

INSERT INTO terms (id,name,begins,ends) VALUES
    ('seed-5-term', '星海师范大学 · 示例学期', TIMESTAMPADD(DAY,-14,@cf_monday), TIMESTAMPADD(DAY,111,@cf_monday));

INSERT INTO cohorts (id,name,year_label) VALUES
    ('seed-cohort', 'S5 学习一班', '示例年级');

INSERT INTO people (id,kind,code,name,email,cohort) VALUES
    ('seed-5-t-01', 'teacher', 'S5T01', '顾文博', 'seed-5-t-01@school-5.campusflow.invalid', ''),
    ('seed-5-t-02', 'teacher', 'S5T02', '顾静怡', 'seed-5-t-02@school-5.campusflow.invalid', ''),
    ('seed-5-t-03', 'teacher', 'S5T03', '顾志远', 'seed-5-t-03@school-5.campusflow.invalid', ''),
    ('seed-5-t-04', 'teacher', 'S5T04', '顾嘉宁', 'seed-5-t-04@school-5.campusflow.invalid', ''),
    ('seed-5-t-05', 'teacher', 'S5T05', '顾慧敏', 'seed-5-t-05@school-5.campusflow.invalid', ''),
    ('seed-5-s-01', 'student', 'S5X01', '顾晨曦', 'seed-5-s-01@school-5.campusflow.invalid', 'S5 学习一班'),
    ('seed-5-s-02', 'student', 'S5X02', '顾思远', 'seed-5-s-02@school-5.campusflow.invalid', 'S5 学习一班'),
    ('seed-5-s-03', 'student', 'S5X03', '顾雨桐', 'seed-5-s-03@school-5.campusflow.invalid', 'S5 学习一班'),
    ('seed-5-s-04', 'student', 'S5X04', '顾嘉乐', 'seed-5-s-04@school-5.campusflow.invalid', 'S5 学习一班'),
    ('seed-5-s-05', 'student', 'S5X05', '顾子涵', 'seed-5-s-05@school-5.campusflow.invalid', 'S5 学习一班'),
    ('seed-5-s-06', 'student', 'S5X06', '顾若溪', 'seed-5-s-06@school-5.campusflow.invalid', 'S5 学习一班'),
    ('seed-5-s-07', 'student', 'S5X07', '顾明宇', 'seed-5-s-07@school-5.campusflow.invalid', 'S5 学习一班'),
    ('seed-5-s-08', 'student', 'S5X08', '顾安琪', 'seed-5-s-08@school-5.campusflow.invalid', 'S5 学习一班'),
    ('seed-5-s-09', 'student', 'S5X09', '顾宇轩', 'seed-5-s-09@school-5.campusflow.invalid', 'S5 学习一班'),
    ('seed-5-s-10', 'student', 'S5X10', '顾悦然', 'seed-5-s-10@school-5.campusflow.invalid', 'S5 学习一班');

INSERT INTO users (id,email,name,password,role) VALUES
    ('seed-admin', 'admin@school-5.campusflow.invalid', 'admin', @cf_fixture_hash, 'admin'),
    ('u-seed-5-t-01', 'seed-5-t-01@school-5.campusflow.invalid', '顾文博', @cf_fixture_hash, 'teacher'),
    ('u-seed-5-t-02', 'seed-5-t-02@school-5.campusflow.invalid', '顾静怡', @cf_fixture_hash, 'teacher'),
    ('u-seed-5-t-03', 'seed-5-t-03@school-5.campusflow.invalid', '顾志远', @cf_fixture_hash, 'teacher'),
    ('u-seed-5-t-04', 'seed-5-t-04@school-5.campusflow.invalid', '顾嘉宁', @cf_fixture_hash, 'teacher'),
    ('u-seed-5-t-05', 'seed-5-t-05@school-5.campusflow.invalid', '顾慧敏', @cf_fixture_hash, 'teacher'),
    ('u-seed-5-s-01', 'seed-5-s-01@school-5.campusflow.invalid', '顾晨曦', @cf_fixture_hash, 'student'),
    ('u-seed-5-s-02', 'seed-5-s-02@school-5.campusflow.invalid', '顾思远', @cf_fixture_hash, 'student'),
    ('u-seed-5-s-03', 'seed-5-s-03@school-5.campusflow.invalid', '顾雨桐', @cf_fixture_hash, 'student'),
    ('u-seed-5-s-04', 'seed-5-s-04@school-5.campusflow.invalid', '顾嘉乐', @cf_fixture_hash, 'student'),
    ('u-seed-5-s-05', 'seed-5-s-05@school-5.campusflow.invalid', '顾子涵', @cf_fixture_hash, 'student'),
    ('u-seed-5-s-06', 'seed-5-s-06@school-5.campusflow.invalid', '顾若溪', @cf_fixture_hash, 'student'),
    ('u-seed-5-s-07', 'seed-5-s-07@school-5.campusflow.invalid', '顾明宇', @cf_fixture_hash, 'student'),
    ('u-seed-5-s-08', 'seed-5-s-08@school-5.campusflow.invalid', '顾安琪', @cf_fixture_hash, 'student'),
    ('u-seed-5-s-09', 'seed-5-s-09@school-5.campusflow.invalid', '顾宇轩', @cf_fixture_hash, 'student'),
    ('u-seed-5-s-10', 'seed-5-s-10@school-5.campusflow.invalid', '顾悦然', @cf_fixture_hash, 'student');

INSERT INTO courses (id,code,title,description) VALUES
    ('seed-5-course-01', 'S5C01', '高等数学', '预置教学课程'),
    ('seed-5-course-02', 'S5C02', '大学英语', '预置教学课程'),
    ('seed-5-course-03', 'S5C03', '计算机基础', '预置教学课程'),
    ('seed-5-course-04', 'S5C04', '学术写作', '预置教学课程'),
    ('seed-5-course-05', 'S5C05', '大学物理', '预置教学课程');

INSERT INTO classrooms (id,name,location) VALUES
    ('seed-room-01', '教学楼 201 室', '教学楼二层'),
    ('seed-room-02', '教学楼 202 室', '教学楼二层'),
    ('seed-room-03', '教学楼 203 室', '教学楼二层'),
    ('seed-room-04', '教学楼 204 室', '教学楼二层'),
    ('seed-room-05', '教学楼 205 室', '教学楼二层');

INSERT INTO sections (id,course_id,term_id,code,teacher_id,cohort,weekday,starts,finishes,room) VALUES
    ('seed-5-section-01', 'seed-5-course-01', 'seed-5-term', 'S5J01', 'seed-5-t-01', 'S5 学习一班', 1, '09:00:00', '10:30:00', '教学楼 201 室'),
    ('seed-5-section-02', 'seed-5-course-02', 'seed-5-term', 'S5J02', 'seed-5-t-02', 'S5 学习一班', 2, '14:00:00', '15:30:00', '教学楼 202 室'),
    ('seed-5-section-03', 'seed-5-course-03', 'seed-5-term', 'S5J03', 'seed-5-t-03', 'S5 学习一班', 3, '09:00:00', '10:30:00', '教学楼 203 室'),
    ('seed-5-section-04', 'seed-5-course-04', 'seed-5-term', 'S5J04', 'seed-5-t-04', 'S5 学习一班', 4, '14:00:00', '15:30:00', '教学楼 204 室'),
    ('seed-5-section-05', 'seed-5-course-05', 'seed-5-term', 'S5J05', 'seed-5-t-05', 'S5 学习一班', 5, '09:00:00', '10:30:00', '教学楼 205 室');

INSERT INTO enrollments (section_id,student_id) VALUES
    ('seed-5-section-01', 'seed-5-s-01'),
    ('seed-5-section-02', 'seed-5-s-01'),
    ('seed-5-section-03', 'seed-5-s-01'),
    ('seed-5-section-02', 'seed-5-s-02'),
    ('seed-5-section-03', 'seed-5-s-02'),
    ('seed-5-section-04', 'seed-5-s-02'),
    ('seed-5-section-03', 'seed-5-s-03'),
    ('seed-5-section-04', 'seed-5-s-03'),
    ('seed-5-section-05', 'seed-5-s-03'),
    ('seed-5-section-04', 'seed-5-s-04'),
    ('seed-5-section-05', 'seed-5-s-04'),
    ('seed-5-section-01', 'seed-5-s-04'),
    ('seed-5-section-05', 'seed-5-s-05'),
    ('seed-5-section-01', 'seed-5-s-05'),
    ('seed-5-section-02', 'seed-5-s-05'),
    ('seed-5-section-01', 'seed-5-s-06'),
    ('seed-5-section-02', 'seed-5-s-06'),
    ('seed-5-section-03', 'seed-5-s-06'),
    ('seed-5-section-02', 'seed-5-s-07'),
    ('seed-5-section-03', 'seed-5-s-07'),
    ('seed-5-section-04', 'seed-5-s-07'),
    ('seed-5-section-03', 'seed-5-s-08'),
    ('seed-5-section-04', 'seed-5-s-08'),
    ('seed-5-section-05', 'seed-5-s-08'),
    ('seed-5-section-04', 'seed-5-s-09'),
    ('seed-5-section-05', 'seed-5-s-09'),
    ('seed-5-section-01', 'seed-5-s-09'),
    ('seed-5-section-05', 'seed-5-s-10'),
    ('seed-5-section-01', 'seed-5-s-10'),
    ('seed-5-section-02', 'seed-5-s-10');

INSERT INTO lessons (id,section_id,title,held_on,agenda) VALUES
    ('seed-5-lesson-01', 'seed-5-section-01', '高等数学 · 课程导学', TIMESTAMPADD(DAY,7,@cf_monday), '教学计划与课程概览'),
    ('seed-5-lesson-02', 'seed-5-section-02', '大学英语 · 课程导学', TIMESTAMPADD(DAY,8,@cf_monday), '教学计划与课程概览'),
    ('seed-5-lesson-03', 'seed-5-section-03', '计算机基础 · 课程导学', TIMESTAMPADD(DAY,9,@cf_monday), '教学计划与课程概览'),
    ('seed-5-lesson-04', 'seed-5-section-04', '学术写作 · 课程导学', TIMESTAMPADD(DAY,10,@cf_monday), '教学计划与课程概览'),
    ('seed-5-lesson-05', 'seed-5-section-05', '大学物理 · 课程导学', TIMESTAMPADD(DAY,11,@cf_monday), '教学计划与课程概览');

INSERT INTO app_settings (name,setting_value) VALUES
    ('current_term', 'seed-5-term'),
    ('school_seed_v1', '5');

COMMIT;

SET @cf_fixture_hash = NULL;
SET @cf_monday = NULL;
