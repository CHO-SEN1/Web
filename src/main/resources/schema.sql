CREATE TABLE IF NOT EXISTS schools (
 id VARCHAR(8) PRIMARY KEY,
 name VARCHAR(100) NOT NULL UNIQUE
);
CREATE TABLE IF NOT EXISTS users (
 id VARCHAR(36) PRIMARY KEY, email VARCHAR(254) NOT NULL UNIQUE, name VARCHAR(80) NOT NULL,
 password VARCHAR(220) NOT NULL, role VARCHAR(12) NOT NULL, active BOOLEAN NOT NULL DEFAULT TRUE,
 created TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE TABLE IF NOT EXISTS account_security (
 user_id VARCHAR(36) PRIMARY KEY, verified_email VARCHAR(254) UNIQUE,
 must_change BOOLEAN NOT NULL DEFAULT FALSE,
 FOREIGN KEY(user_id) REFERENCES users(id)
);
CREATE TABLE IF NOT EXISTS account_codes (
 user_id VARCHAR(36) NOT NULL, purpose VARCHAR(20) NOT NULL, recipient VARCHAR(254) NOT NULL,
 digest VARCHAR(100) NOT NULL, sent BIGINT NOT NULL, expires BIGINT NOT NULL, attempts INT NOT NULL DEFAULT 0,
 credential_stamp VARCHAR(220) NOT NULL,
 PRIMARY KEY(user_id,purpose), FOREIGN KEY(user_id) REFERENCES users(id)
);
CREATE TABLE IF NOT EXISTS account_usernames (
 user_id VARCHAR(36) PRIMARY KEY,
 username VARCHAR(80) NOT NULL,
 username_key VARBINARY(320) NOT NULL UNIQUE,
 FOREIGN KEY(user_id) REFERENCES users(id)
);
CREATE TABLE IF NOT EXISTS school_logins (
 user_id VARCHAR(36) PRIMARY KEY,
 login_role VARCHAR(12) NOT NULL,
 username VARCHAR(80) NOT NULL,
 username_key VARBINARY(320) NOT NULL,
 UNIQUE(login_role,username_key),
 FOREIGN KEY(user_id) REFERENCES users(id)
);
CREATE TABLE IF NOT EXISTS people (
 id VARCHAR(36) PRIMARY KEY, kind VARCHAR(12) NOT NULL, code VARCHAR(64) NOT NULL,
 name VARCHAR(80) NOT NULL, email VARCHAR(254) NOT NULL UNIQUE, cohort VARCHAR(100) NOT NULL DEFAULT '',
 program VARCHAR(100) NOT NULL DEFAULT '', archived BOOLEAN NOT NULL DEFAULT FALSE, UNIQUE(kind,code)
);
CREATE TABLE IF NOT EXISTS terms (
 id VARCHAR(36) PRIMARY KEY, name VARCHAR(100) NOT NULL UNIQUE, begins DATE NOT NULL, ends DATE NOT NULL
);
CREATE TABLE IF NOT EXISTS courses (
 id VARCHAR(36) PRIMARY KEY, code VARCHAR(64) NOT NULL UNIQUE, title VARCHAR(120) NOT NULL,
 description VARCHAR(2000) NOT NULL DEFAULT '', archived BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE TABLE IF NOT EXISTS sections (
 id VARCHAR(36) PRIMARY KEY, course_id VARCHAR(36) NOT NULL,
 term_id VARCHAR(36) NOT NULL, code VARCHAR(64) NOT NULL,
 teacher_id VARCHAR(36) NOT NULL, cohort VARCHAR(100) NOT NULL DEFAULT '',
 weekday INT NOT NULL CHECK(weekday BETWEEN 1 AND 7), starts TIME NOT NULL, finishes TIME NOT NULL,
 room VARCHAR(100) NOT NULL, archived BOOLEAN NOT NULL DEFAULT FALSE, UNIQUE(term_id,code),
 FOREIGN KEY(course_id) REFERENCES courses(id),
 FOREIGN KEY(term_id) REFERENCES terms(id),
 FOREIGN KEY(teacher_id) REFERENCES people(id)
);
CREATE TABLE IF NOT EXISTS enrollments (
 section_id VARCHAR(36) NOT NULL, student_id VARCHAR(36) NOT NULL,
 PRIMARY KEY(section_id,student_id),
 FOREIGN KEY(section_id) REFERENCES sections(id),
 FOREIGN KEY(student_id) REFERENCES people(id)
);
CREATE TABLE IF NOT EXISTS media (
 id VARCHAR(36) PRIMARY KEY, filename VARCHAR(200) NOT NULL, user_id VARCHAR(36) NOT NULL,
 FOREIGN KEY(user_id) REFERENCES users(id)
);
CREATE TABLE IF NOT EXISTS decks (
 id VARCHAR(36) PRIMARY KEY, section_id VARCHAR(36) NOT NULL, name VARCHAR(200) NOT NULL,
 pages INT NOT NULL, created TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 FOREIGN KEY(section_id) REFERENCES sections(id)
);
CREATE TABLE IF NOT EXISTS lessons (
 id VARCHAR(36) PRIMARY KEY, section_id VARCHAR(36) NOT NULL,
 title VARCHAR(140) NOT NULL, held_on DATE NOT NULL, agenda VARCHAR(3000) NOT NULL DEFAULT '',
 progress VARCHAR(3000) NOT NULL DEFAULT '', deck_id VARCHAR(36),
 state VARCHAR(12) NOT NULL DEFAULT 'planned', page_no INT NOT NULL DEFAULT 1, revision INT NOT NULL DEFAULT 0,
 attendance_until BIGINT NOT NULL DEFAULT 0,
 FOREIGN KEY(section_id) REFERENCES sections(id),
 FOREIGN KEY(deck_id) REFERENCES decks(id)
);
CREATE TABLE IF NOT EXISTS feedback (
 lesson_id VARCHAR(36) NOT NULL, page_no INT NOT NULL, student_id VARCHAR(36) NOT NULL,
 x DOUBLE, y DOUBLE, note VARCHAR(360) NOT NULL DEFAULT '', created TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 PRIMARY KEY(lesson_id,page_no,student_id),
 FOREIGN KEY(lesson_id) REFERENCES lessons(id),
 FOREIGN KEY(student_id) REFERENCES people(id)
);
CREATE TABLE IF NOT EXISTS review_items (
 id VARCHAR(36) PRIMARY KEY, section_id VARCHAR(36) NOT NULL,
 source_lesson VARCHAR(36) NOT NULL, page_no INT NOT NULL,
 target_lesson VARCHAR(36), resolved BOOLEAN NOT NULL DEFAULT FALSE, UNIQUE(source_lesson,page_no),
 FOREIGN KEY(section_id) REFERENCES sections(id),
 FOREIGN KEY(source_lesson) REFERENCES lessons(id),
 FOREIGN KEY(target_lesson) REFERENCES lessons(id)
);
CREATE TABLE IF NOT EXISTS announcements (
 id VARCHAR(36) PRIMARY KEY, section_id VARCHAR(36),
 audience VARCHAR(12) NOT NULL DEFAULT 'all', author_id VARCHAR(36) NOT NULL,
 title VARCHAR(140) NOT NULL, body VARCHAR(4000) NOT NULL, created TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 FOREIGN KEY(section_id) REFERENCES sections(id),
 FOREIGN KEY(author_id) REFERENCES users(id)
);
CREATE TABLE IF NOT EXISTS resources (
 id VARCHAR(36) PRIMARY KEY, section_id VARCHAR(36) NOT NULL, chapter VARCHAR(100) NOT NULL,
 title VARCHAR(140) NOT NULL, link VARCHAR(1000) NOT NULL DEFAULT '', media_id VARCHAR(36),
 FOREIGN KEY(section_id) REFERENCES sections(id),
 FOREIGN KEY(media_id) REFERENCES media(id)
);
CREATE TABLE IF NOT EXISTS assignments (
 id VARCHAR(36) PRIMARY KEY, section_id VARCHAR(36) NOT NULL, title VARCHAR(140) NOT NULL,
 body VARCHAR(4000) NOT NULL, deadline DATETIME NOT NULL, max_score DECIMAL(8,2) NOT NULL,
 allow_late BOOLEAN NOT NULL DEFAULT FALSE, media_id VARCHAR(36),
 FOREIGN KEY(section_id) REFERENCES sections(id),
 FOREIGN KEY(media_id) REFERENCES media(id)
);
CREATE TABLE IF NOT EXISTS submissions (
 assignment_id VARCHAR(36) NOT NULL, student_id VARCHAR(36) NOT NULL,
 body VARCHAR(4000) NOT NULL, media_id VARCHAR(36), state VARCHAR(12) NOT NULL,
 submitted DATETIME, score DECIMAL(8,2), comment_text VARCHAR(2000) NOT NULL DEFAULT '',
 PRIMARY KEY(assignment_id,student_id),
 FOREIGN KEY(assignment_id) REFERENCES assignments(id),
 FOREIGN KEY(student_id) REFERENCES people(id),
 FOREIGN KEY(media_id) REFERENCES media(id)
);
CREATE TABLE IF NOT EXISTS grades (
 section_id VARCHAR(36) NOT NULL, student_id VARCHAR(36) NOT NULL,
 score DECIMAL(5,2) NOT NULL, published BOOLEAN NOT NULL DEFAULT FALSE, PRIMARY KEY(section_id,student_id),
 FOREIGN KEY(section_id) REFERENCES sections(id),
 FOREIGN KEY(student_id) REFERENCES people(id)
);
CREATE TABLE IF NOT EXISTS attendance (
 lesson_id VARCHAR(36) NOT NULL, student_id VARCHAR(36) NOT NULL,
 state VARCHAR(12) NOT NULL, reason VARCHAR(500) NOT NULL, updated TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 PRIMARY KEY(lesson_id,student_id),
 FOREIGN KEY(lesson_id) REFERENCES lessons(id),
 FOREIGN KEY(student_id) REFERENCES people(id)
);
CREATE TABLE IF NOT EXISTS requests (
 id VARCHAR(36) PRIMARY KEY, section_id VARCHAR(36), lesson_id VARCHAR(36),
 user_id VARCHAR(36) NOT NULL, kind VARCHAR(12) NOT NULL, body VARCHAR(1200) NOT NULL,
 state VARCHAR(12) NOT NULL DEFAULT 'pending', answer VARCHAR(700) NOT NULL DEFAULT '',
 created TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 FOREIGN KEY(section_id) REFERENCES sections(id),
 FOREIGN KEY(lesson_id) REFERENCES lessons(id),
 FOREIGN KEY(user_id) REFERENCES users(id)
);
CREATE TABLE IF NOT EXISTS questions (
 id VARCHAR(36) PRIMARY KEY, section_id VARCHAR(36) NOT NULL,
 user_id VARCHAR(36) NOT NULL, body VARCHAR(1200) NOT NULL,
 personal BOOLEAN NOT NULL DEFAULT FALSE, answer VARCHAR(2000) NOT NULL DEFAULT '',
 created TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 FOREIGN KEY(section_id) REFERENCES sections(id),
 FOREIGN KEY(user_id) REFERENCES users(id)
);
CREATE TABLE IF NOT EXISTS notifications (
 id VARCHAR(36) PRIMARY KEY, user_id VARCHAR(36) NOT NULL, title VARCHAR(160) NOT NULL,
 link VARCHAR(250) NOT NULL DEFAULT '', seen BOOLEAN NOT NULL DEFAULT FALSE, created TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 FOREIGN KEY(user_id) REFERENCES users(id)
);
CREATE TABLE IF NOT EXISTS audit (
 id VARCHAR(36) PRIMARY KEY, actor VARCHAR(36), action VARCHAR(100) NOT NULL,
 detail VARCHAR(1000) NOT NULL DEFAULT '', created TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 FOREIGN KEY(actor) REFERENCES users(id)
);
CREATE TABLE IF NOT EXISTS challenges (
 email VARCHAR(254) NOT NULL, purpose VARCHAR(16) NOT NULL, digest VARCHAR(100) NOT NULL,
 sent BIGINT NOT NULL, expires BIGINT NOT NULL, attempts INT NOT NULL DEFAULT 0,
 PRIMARY KEY(email,purpose)
);
CREATE TABLE IF NOT EXISTS mail_limits (
 address VARCHAR(80) PRIMARY KEY, since_at BIGINT NOT NULL, hits INT NOT NULL
);
CREATE TABLE IF NOT EXISTS import_plans (
 id VARCHAR(36) PRIMARY KEY, actor VARCHAR(36) NOT NULL, payload MEDIUMTEXT NOT NULL, created BIGINT NOT NULL,
 FOREIGN KEY(actor) REFERENCES users(id)
);

CREATE TABLE IF NOT EXISTS remember_tokens (
 digest VARCHAR(64) PRIMARY KEY, user_id VARCHAR(36) NOT NULL, expires BIGINT NOT NULL,
 FOREIGN KEY(user_id) REFERENCES users(id)
);
CREATE TABLE IF NOT EXISTS avatars (
 user_id VARCHAR(36) PRIMARY KEY, file_id VARCHAR(36) NOT NULL,
 FOREIGN KEY(user_id) REFERENCES users(id)
);
CREATE TABLE IF NOT EXISTS lesson_topics (
 id VARCHAR(36) PRIMARY KEY, lesson_id VARCHAR(36) NOT NULL,
 title VARCHAR(140) NOT NULL, page_no INT NOT NULL DEFAULT 0, UNIQUE(lesson_id,title),
 FOREIGN KEY(lesson_id) REFERENCES lessons(id)
);
CREATE TABLE IF NOT EXISTS topic_votes (
 topic_id VARCHAR(36) NOT NULL, student_id VARCHAR(36) NOT NULL,
 rating VARCHAR(12) NOT NULL, note VARCHAR(360) NOT NULL DEFAULT '', pinned BOOLEAN NOT NULL DEFAULT FALSE,
 updated TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP, PRIMARY KEY(topic_id,student_id),
 FOREIGN KEY(topic_id) REFERENCES lesson_topics(id),
 FOREIGN KEY(student_id) REFERENCES people(id)
);
CREATE TABLE IF NOT EXISTS topic_reviews (
 topic_id VARCHAR(36) PRIMARY KEY, target_lesson VARCHAR(36),
 resolved BOOLEAN NOT NULL DEFAULT FALSE,
 FOREIGN KEY(topic_id) REFERENCES lesson_topics(id),
 FOREIGN KEY(target_lesson) REFERENCES lessons(id)
);
CREATE TABLE IF NOT EXISTS cohorts (
 id VARCHAR(36) PRIMARY KEY, name VARCHAR(100) NOT NULL UNIQUE, year_label VARCHAR(20) NOT NULL DEFAULT ''
);
CREATE TABLE IF NOT EXISTS classrooms (
 id VARCHAR(36) PRIMARY KEY, name VARCHAR(100) NOT NULL UNIQUE, location VARCHAR(120) NOT NULL DEFAULT ''
);
CREATE TABLE IF NOT EXISTS periods (
 id VARCHAR(36) PRIMARY KEY, name VARCHAR(60) NOT NULL UNIQUE, starts TIME NOT NULL, finishes TIME NOT NULL
);
CREATE TABLE IF NOT EXISTS app_settings (
 name VARCHAR(80) PRIMARY KEY, setting_value VARCHAR(120) NOT NULL
);
CREATE TABLE IF NOT EXISTS schedule_changes (
 id VARCHAR(36) PRIMARY KEY, section_id VARCHAR(36) NOT NULL,
 original_on DATE NOT NULL, held_on DATE NOT NULL, starts TIME NOT NULL, finishes TIME NOT NULL,
 room VARCHAR(100) NOT NULL, teacher_id VARCHAR(36) NOT NULL, reason VARCHAR(500) NOT NULL,
 created TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP, UNIQUE(section_id,original_on),
 FOREIGN KEY(section_id) REFERENCES sections(id),
 FOREIGN KEY(teacher_id) REFERENCES people(id)
);
CREATE TABLE IF NOT EXISTS assignment_rules (
 assignment_id VARCHAR(36) PRIMARY KEY, resubmit BOOLEAN NOT NULL,
 FOREIGN KEY(assignment_id) REFERENCES assignments(id)
);
CREATE TABLE IF NOT EXISTS submission_notes (
 assignment_id VARCHAR(36) NOT NULL, student_id VARCHAR(36) NOT NULL,
 media_id VARCHAR(36) NOT NULL, PRIMARY KEY(assignment_id,student_id),
 FOREIGN KEY(assignment_id) REFERENCES assignments(id),
 FOREIGN KEY(student_id) REFERENCES people(id),
 FOREIGN KEY(media_id) REFERENCES media(id)
);
CREATE TABLE IF NOT EXISTS question_lessons (
 question_id VARCHAR(36) PRIMARY KEY, lesson_id VARCHAR(36) NOT NULL,
 FOREIGN KEY(question_id) REFERENCES questions(id),
 FOREIGN KEY(lesson_id) REFERENCES lessons(id)
);
CREATE TABLE IF NOT EXISTS grade_changes (
 id VARCHAR(36) PRIMARY KEY, section_id VARCHAR(36) NOT NULL,
 student_id VARCHAR(36) NOT NULL, actor VARCHAR(36) NOT NULL,
 score_before DECIMAL(5,2), score_after DECIMAL(5,2) NOT NULL, created TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 FOREIGN KEY(section_id) REFERENCES sections(id),
 FOREIGN KEY(student_id) REFERENCES people(id),
 FOREIGN KEY(actor) REFERENCES users(id)
);

CREATE TABLE IF NOT EXISTS grade_publications (
 section_id VARCHAR(36) NOT NULL, student_id VARCHAR(36) NOT NULL,
 score DECIMAL(5,2) NOT NULL, PRIMARY KEY(section_id,student_id),
 FOREIGN KEY(section_id) REFERENCES sections(id),
 FOREIGN KEY(student_id) REFERENCES people(id)
);

CREATE TABLE IF NOT EXISTS chat_friendships (
 user_a VARCHAR(36) NOT NULL, user_b VARCHAR(36) NOT NULL, requested_by VARCHAR(36) NOT NULL,
 state VARCHAR(12) NOT NULL DEFAULT 'pending', created TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 PRIMARY KEY(user_a,user_b), INDEX chat_friendships (user_b,state),
 FOREIGN KEY(user_a) REFERENCES users(id), FOREIGN KEY(user_b) REFERENCES users(id)
);
CREATE TABLE IF NOT EXISTS chat_messages (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, thread_key VARCHAR(75) NOT NULL,
 sender_id VARCHAR(36) NOT NULL, recipient_id VARCHAR(36) NOT NULL, nonce VARCHAR(36) NOT NULL,
 body VARCHAR(2000) NOT NULL, created TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 UNIQUE(thread_key,sender_id,nonce), INDEX chat_messages (thread_key,id)
);
CREATE TABLE IF NOT EXISTS chat_read_positions (
 viewer_id VARCHAR(36) NOT NULL, thread_key VARCHAR(75) NOT NULL, last_read BIGINT NOT NULL,
 PRIMARY KEY(viewer_id,thread_key)
);
CREATE TABLE IF NOT EXISTS import_alerts (
 actor VARCHAR(36) PRIMARY KEY, problems INT NOT NULL, report MEDIUMTEXT NOT NULL,
 updated TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 FOREIGN KEY(actor) REFERENCES users(id)
);

-- 校园社区：每个校内账号拥有独立于教务档案的社区身份。
CREATE TABLE IF NOT EXISTS community_profiles (
 user_id VARCHAR(36) PRIMARY KEY,
 nickname VARCHAR(24) NOT NULL,
 avatar_file_id VARCHAR(36),
 gender VARCHAR(12) NOT NULL DEFAULT '',
 bio VARCHAR(240) NOT NULL DEFAULT '',
 created TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 updated TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 FOREIGN KEY(user_id) REFERENCES users(id)
);
CREATE TABLE IF NOT EXISTS community_posts (
 id VARCHAR(36) PRIMARY KEY,
 user_id VARCHAR(36) NOT NULL,
 body VARCHAR(2000) NOT NULL DEFAULT '',
 state VARCHAR(12) NOT NULL DEFAULT 'published',
 created TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 removed_by VARCHAR(36),
 removed_at TIMESTAMP,
 FOREIGN KEY(user_id) REFERENCES users(id),
 FOREIGN KEY(removed_by) REFERENCES users(id)
);
CREATE TABLE IF NOT EXISTS community_post_images (
 id VARCHAR(36) PRIMARY KEY,
 post_id VARCHAR(36) NOT NULL,
 sort_order INT NOT NULL DEFAULT 0,
 width INT NOT NULL DEFAULT 0,
 height INT NOT NULL DEFAULT 0,
 created TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 FOREIGN KEY(post_id) REFERENCES community_posts(id)
);
CREATE TABLE IF NOT EXISTS community_comments (
 id VARCHAR(36) PRIMARY KEY,
 post_id VARCHAR(36) NOT NULL,
 user_id VARCHAR(36) NOT NULL,
 parent_id VARCHAR(36),
 reply_to_user VARCHAR(36),
 body VARCHAR(1000) NOT NULL,
 state VARCHAR(12) NOT NULL DEFAULT 'published',
 created TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 removed_by VARCHAR(36),
 removed_at TIMESTAMP,
 FOREIGN KEY(post_id) REFERENCES community_posts(id),
 FOREIGN KEY(user_id) REFERENCES users(id),
 FOREIGN KEY(removed_by) REFERENCES users(id)
);
CREATE TABLE IF NOT EXISTS community_likes (
 post_id VARCHAR(36) NOT NULL,
 user_id VARCHAR(36) NOT NULL,
 created TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 PRIMARY KEY(post_id,user_id),
 FOREIGN KEY(post_id) REFERENCES community_posts(id),
 FOREIGN KEY(user_id) REFERENCES users(id)
);
CREATE TABLE IF NOT EXISTS community_favorites (
 post_id VARCHAR(36) NOT NULL,
 user_id VARCHAR(36) NOT NULL,
 created TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 PRIMARY KEY(post_id,user_id),
 FOREIGN KEY(post_id) REFERENCES community_posts(id),
 FOREIGN KEY(user_id) REFERENCES users(id)
);
CREATE TABLE IF NOT EXISTS community_follows (
 follower_id VARCHAR(36) NOT NULL,
 followee_id VARCHAR(36) NOT NULL,
 created TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 PRIMARY KEY(follower_id,followee_id),
 FOREIGN KEY(follower_id) REFERENCES users(id),
 FOREIGN KEY(followee_id) REFERENCES users(id)
);
CREATE TABLE IF NOT EXISTS community_messages (
 id VARCHAR(36) PRIMARY KEY,
 sender_id VARCHAR(36) NOT NULL,
 recipient_id VARCHAR(36) NOT NULL,
 body VARCHAR(1000) NOT NULL,
 sent BIGINT NOT NULL,
 created TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 read_at TIMESTAMP,
 FOREIGN KEY(sender_id) REFERENCES users(id),
 FOREIGN KEY(recipient_id) REFERENCES users(id)
);
CREATE TABLE IF NOT EXISTS community_notifications (
 id VARCHAR(36) PRIMARY KEY,
 user_id VARCHAR(36) NOT NULL,
 actor_id VARCHAR(36) NOT NULL,
 kind VARCHAR(16) NOT NULL,
 post_id VARCHAR(36),
 comment_id VARCHAR(36),
 message_id VARCHAR(36),
 seen BOOLEAN NOT NULL DEFAULT FALSE,
 created TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 FOREIGN KEY(user_id) REFERENCES users(id),
 FOREIGN KEY(actor_id) REFERENCES users(id)
);
CREATE TABLE IF NOT EXISTS community_reports (
 id VARCHAR(36) PRIMARY KEY,
 reporter_id VARCHAR(36) NOT NULL,
 target_type VARCHAR(12) NOT NULL,
 target_id VARCHAR(36) NOT NULL,
 post_id VARCHAR(36),
 reason VARCHAR(24) NOT NULL,
 detail VARCHAR(500) NOT NULL DEFAULT '',
 state VARCHAR(12) NOT NULL DEFAULT 'pending',
 created TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 resolved_by VARCHAR(36),
 resolved_at TIMESTAMP,
 resolution VARCHAR(200) NOT NULL DEFAULT '',
 FOREIGN KEY(reporter_id) REFERENCES users(id),
 FOREIGN KEY(resolved_by) REFERENCES users(id)
);

CREATE TABLE IF NOT EXISTS ai_conversations (
 id VARCHAR(36) PRIMARY KEY, student_id VARCHAR(36) NOT NULL, section_id VARCHAR(36),
 title VARCHAR(140) NOT NULL, created TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 updated TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 FOREIGN KEY(student_id) REFERENCES people(id),
 FOREIGN KEY(section_id) REFERENCES sections(id)
);
CREATE TABLE IF NOT EXISTS ai_chat_turns (
 id VARCHAR(36) PRIMARY KEY, conversation_id VARCHAR(36) NOT NULL, turn_no INT NOT NULL,
 question TEXT NOT NULL, answer MEDIUMTEXT NOT NULL, mode VARCHAR(24) NOT NULL,
 sources MEDIUMTEXT NOT NULL, source_status VARCHAR(30) NOT NULL,
 created TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 UNIQUE(conversation_id,turn_no),
 FOREIGN KEY(conversation_id) REFERENCES ai_conversations(id)
);

CREATE TABLE IF NOT EXISTS ai_flip_sessions (
 id VARCHAR(36) PRIMARY KEY, student_id VARCHAR(36) NOT NULL, section_id VARCHAR(36) NOT NULL,
 topic_id VARCHAR(36) NOT NULL, topic_title VARCHAR(140) NOT NULL, state VARCHAR(20) NOT NULL,
 initial_explanation TEXT, initial_feedback TEXT, key_condition TEXT, misconception TEXT, follow_up TEXT,
 revision TEXT, revision_feedback TEXT, variant_question TEXT, variant_options TEXT,
 correct_index INT, rationale TEXT, selected_index INT, correct BOOLEAN,
 material_based BOOLEAN, created TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 updated TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 FOREIGN KEY(student_id) REFERENCES people(id),
 FOREIGN KEY(section_id) REFERENCES sections(id),
 FOREIGN KEY(topic_id) REFERENCES lesson_topics(id)
);

CREATE TABLE IF NOT EXISTS ai_knowledge_edges (
 section_id VARCHAR(36) NOT NULL, from_node VARCHAR(36) NOT NULL, to_node VARCHAR(36) NOT NULL,
 relation VARCHAR(20) NOT NULL, PRIMARY KEY(section_id,from_node,to_node,relation),
 FOREIGN KEY(section_id) REFERENCES sections(id)
);
CREATE TABLE IF NOT EXISTS ai_chat_topics (
 conversation_id VARCHAR(36) PRIMARY KEY, topic_id VARCHAR(36) NOT NULL,
 FOREIGN KEY(conversation_id) REFERENCES ai_conversations(id),
 FOREIGN KEY(topic_id) REFERENCES lesson_topics(id)
);
CREATE TABLE IF NOT EXISTS ai_quizzes (
 id VARCHAR(36) PRIMARY KEY, section_id VARCHAR(36) NOT NULL, topic_id VARCHAR(36) NOT NULL,
 student_id VARCHAR(36), kind VARCHAR(12) NOT NULL, question TEXT NOT NULL, options_json TEXT NOT NULL,
 correct_index INT NOT NULL, rationale TEXT NOT NULL, created TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 FOREIGN KEY(section_id) REFERENCES sections(id),
 FOREIGN KEY(topic_id) REFERENCES lesson_topics(id),
 FOREIGN KEY(student_id) REFERENCES people(id)
);
CREATE TABLE IF NOT EXISTS ai_quiz_attempts (
 quiz_id VARCHAR(36) NOT NULL, student_id VARCHAR(36) NOT NULL, selected_index INT NOT NULL,
 correct BOOLEAN NOT NULL, created TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 PRIMARY KEY(quiz_id,student_id),
 FOREIGN KEY(quiz_id) REFERENCES ai_quizzes(id),
 FOREIGN KEY(student_id) REFERENCES people(id)
);
CREATE TABLE IF NOT EXISTS ai_usage_events (
 id VARCHAR(36) PRIMARY KEY, account_id VARCHAR(36) NOT NULL, model VARCHAR(120) NOT NULL,
 purpose VARCHAR(30) NOT NULL, state VARCHAR(16) NOT NULL, input_tokens INT, output_tokens INT,
 cache_hit_tokens INT, cache_miss_tokens INT, reasoning_tokens INT, estimated_cost DECIMAL(12,8),
 created TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 FOREIGN KEY(account_id) REFERENCES users(id)
);
CREATE TABLE IF NOT EXISTS ai_review_progress (
 student_id VARCHAR(36) NOT NULL, section_id VARCHAR(36) NOT NULL, node_id VARCHAR(36) NOT NULL,
 reviewed BOOLEAN NOT NULL DEFAULT FALSE, next_review DATE, updated TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 PRIMARY KEY(student_id,section_id,node_id),
 FOREIGN KEY(student_id) REFERENCES people(id), FOREIGN KEY(section_id) REFERENCES sections(id)
);
CREATE TABLE IF NOT EXISTS ai_diagnostics (
 student_id VARCHAR(36) NOT NULL, section_id VARCHAR(36) NOT NULL, node_id VARCHAR(36) NOT NULL,
 evidence_hash VARCHAR(64) NOT NULL, result_json MEDIUMTEXT NOT NULL, updated TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 PRIMARY KEY(student_id,section_id,node_id),
 FOREIGN KEY(student_id) REFERENCES people(id), FOREIGN KEY(section_id) REFERENCES sections(id)
);

CREATE TABLE IF NOT EXISTS library_progress (
 user_id VARCHAR(36) NOT NULL, book_id VARCHAR(48) NOT NULL,
 chapter_no INT NOT NULL, last_read TIMESTAMP(3) NOT NULL,
 PRIMARY KEY(user_id,book_id), FOREIGN KEY(user_id) REFERENCES users(id)
);
CREATE TABLE IF NOT EXISTS library_interests (
 user_id VARCHAR(36) NOT NULL, category VARCHAR(32) NOT NULL,
 PRIMARY KEY(user_id,category), FOREIGN KEY(user_id) REFERENCES users(id)
);

CREATE TABLE IF NOT EXISTS lesson_stages (
 id VARCHAR(36) PRIMARY KEY,
 lesson_id VARCHAR(36) NOT NULL,
 title VARCHAR(140) NOT NULL,
 description VARCHAR(1200) NOT NULL DEFAULT '',
 objective VARCHAR(1000) NOT NULL DEFAULT '',
 duration_minutes INT NOT NULL DEFAULT 10 CHECK(duration_minutes BETWEEN 1 AND 180),
 stage_order INT NOT NULL,
 state VARCHAR(12) NOT NULL DEFAULT 'pending' CHECK(state IN ('pending','active','completed')),
 start_time DATETIME NULL,
 end_time DATETIME NULL,
 created TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 UNIQUE(lesson_id,stage_order),
 FOREIGN KEY(lesson_id) REFERENCES lessons(id) ON DELETE CASCADE
);
CREATE TABLE IF NOT EXISTS lesson_quizzes (
 id VARCHAR(36) PRIMARY KEY,
 lesson_id VARCHAR(36) NOT NULL,
 question VARCHAR(1000) NOT NULL,
 option_a VARCHAR(300) NOT NULL,
 option_b VARCHAR(300) NOT NULL,
 option_c VARCHAR(300) NOT NULL,
 option_d VARCHAR(300) NOT NULL,
 correct_option TINYINT NOT NULL CHECK(correct_option BETWEEN 1 AND 4),
 explanation VARCHAR(1200) NOT NULL DEFAULT '',
 state VARCHAR(12) NOT NULL DEFAULT 'draft' CHECK(state IN ('draft','open','closed')),
 created TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 published_at DATETIME NULL,
 closed_at DATETIME NULL,
 FOREIGN KEY(lesson_id) REFERENCES lessons(id) ON DELETE CASCADE
);
CREATE TABLE IF NOT EXISTS lesson_quiz_answers (
 quiz_id VARCHAR(36) NOT NULL,
 student_id VARCHAR(36) NOT NULL,
 selected_option TINYINT NOT NULL CHECK(selected_option BETWEEN 1 AND 4),
 is_correct BOOLEAN NOT NULL,
 submitted_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 PRIMARY KEY(quiz_id,student_id),
 FOREIGN KEY(quiz_id) REFERENCES lesson_quizzes(id) ON DELETE CASCADE,
 FOREIGN KEY(student_id) REFERENCES people(id)
);

-- 校园互助站：普通动态可以没有这一行，按 daily 处理；已有数据无需迁移。
CREATE TABLE IF NOT EXISTS community_post_meta (
 post_id VARCHAR(36) PRIMARY KEY,
 kind VARCHAR(16) NOT NULL DEFAULT 'daily',
 resolved BOOLEAN NOT NULL DEFAULT FALSE,
 location VARCHAR(120) NOT NULL DEFAULT '',
 accepted_comment_id VARCHAR(36),
 updated TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 FOREIGN KEY(post_id) REFERENCES community_posts(id),
 FOREIGN KEY(accepted_comment_id) REFERENCES community_comments(id)
);
