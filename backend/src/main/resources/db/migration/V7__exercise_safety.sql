-- Which body areas each exercise puts load on. The safety rules use this to remove exercises that clash with a
-- CONFIRMED injury or restriction. Shared migration (H2 + PostgreSQL).
--
-- IMPORTANT: these tags are an illustrative first version, a judgment call by the developers, NOT medical advice.
-- A professional should review them before real use. An exercise WITHOUT a row in exercise_profile is "unknown",
-- which is different from a row with no stress rows ("known to load nothing in particular", e.g. an easy walk).

CREATE TABLE exercise_profile (
    name VARCHAR(120) PRIMARY KEY      -- must match workout_exercise.name (compared case-insensitively)
);

CREATE TABLE exercise_stress (
    exercise_name VARCHAR(120) NOT NULL REFERENCES exercise_profile(name) ON DELETE CASCADE,
    body_area     VARCHAR(20)  NOT NULL CHECK (body_area IN
                      ('NECK', 'SHOULDER', 'UPPER_BACK', 'LOWER_BACK', 'ELBOW', 'WRIST', 'HIP', 'KNEE', 'ANKLE')),
    PRIMARY KEY (exercise_name, body_area)
);

INSERT INTO exercise_profile (name) VALUES
 ('200 m sprint'), ('Assisted pull-ups'), ('Barbell row'), ('Bench press'), ('Biceps curl'), ('Bodyweight squats'),
 ('Burpees'), ('Cable crunch'), ('Continuous jog'), ('Cool-down walk'), ('Curls and dips'), ('Glute bridges'),
 ('HIIT bike'), ('Hill sprints'), ('Incline treadmill'), ('Jumping jacks'), ('Jump squats'), ('Mountain climbers'),
 ('Overhead press'), ('Plank'), ('Pull-ups'), ('Push-ups'), ('Reverse lunges'), ('Romanian deadlift'),
 ('Skipping rope'), ('Squat'), ('Stationary bike'), ('Step-ups on a bench'), ('Walking lunges'), ('Warm-up jog');

INSERT INTO exercise_stress (exercise_name, body_area) VALUES
 ('200 m sprint', 'KNEE'), ('200 m sprint', 'ANKLE'), ('200 m sprint', 'HIP'),
 ('Assisted pull-ups', 'SHOULDER'), ('Assisted pull-ups', 'ELBOW'), ('Assisted pull-ups', 'UPPER_BACK'),
 ('Barbell row', 'LOWER_BACK'), ('Barbell row', 'UPPER_BACK'), ('Barbell row', 'ELBOW'),
 ('Bench press', 'SHOULDER'), ('Bench press', 'ELBOW'), ('Bench press', 'WRIST'),
 ('Biceps curl', 'ELBOW'), ('Biceps curl', 'WRIST'),
 ('Bodyweight squats', 'KNEE'), ('Bodyweight squats', 'HIP'),
 ('Burpees', 'WRIST'), ('Burpees', 'SHOULDER'), ('Burpees', 'KNEE'), ('Burpees', 'LOWER_BACK'),
 ('Cable crunch', 'LOWER_BACK'), ('Cable crunch', 'NECK'),
 ('Continuous jog', 'KNEE'), ('Continuous jog', 'ANKLE'), ('Continuous jog', 'HIP'),
 -- Cool-down walk: profiled but no stress rows = known, and loads nothing in particular
 ('Curls and dips', 'ELBOW'), ('Curls and dips', 'SHOULDER'), ('Curls and dips', 'WRIST'),
 ('Glute bridges', 'HIP'),
 ('HIIT bike', 'KNEE'), ('HIIT bike', 'HIP'),
 ('Hill sprints', 'KNEE'), ('Hill sprints', 'ANKLE'), ('Hill sprints', 'HIP'),
 ('Incline treadmill', 'KNEE'), ('Incline treadmill', 'ANKLE'),
 ('Jumping jacks', 'KNEE'), ('Jumping jacks', 'ANKLE'), ('Jumping jacks', 'SHOULDER'),
 ('Jump squats', 'KNEE'), ('Jump squats', 'ANKLE'), ('Jump squats', 'HIP'), ('Jump squats', 'LOWER_BACK'),
 ('Mountain climbers', 'WRIST'), ('Mountain climbers', 'SHOULDER'), ('Mountain climbers', 'HIP'),
 ('Overhead press', 'SHOULDER'), ('Overhead press', 'ELBOW'), ('Overhead press', 'LOWER_BACK'), ('Overhead press', 'NECK'),
 ('Plank', 'SHOULDER'), ('Plank', 'WRIST'),
 ('Pull-ups', 'SHOULDER'), ('Pull-ups', 'ELBOW'), ('Pull-ups', 'UPPER_BACK'),
 ('Push-ups', 'SHOULDER'), ('Push-ups', 'WRIST'), ('Push-ups', 'ELBOW'),
 ('Reverse lunges', 'KNEE'), ('Reverse lunges', 'HIP'),
 ('Romanian deadlift', 'LOWER_BACK'), ('Romanian deadlift', 'HIP'),
 ('Skipping rope', 'ANKLE'), ('Skipping rope', 'KNEE'),
 ('Squat', 'KNEE'), ('Squat', 'HIP'), ('Squat', 'LOWER_BACK'),
 ('Stationary bike', 'KNEE'), ('Stationary bike', 'HIP'),
 ('Step-ups on a bench', 'KNEE'), ('Step-ups on a bench', 'HIP'),
 ('Walking lunges', 'KNEE'), ('Walking lunges', 'HIP'), ('Walking lunges', 'ANKLE'),
 ('Warm-up jog', 'KNEE'), ('Warm-up jog', 'ANKLE');
