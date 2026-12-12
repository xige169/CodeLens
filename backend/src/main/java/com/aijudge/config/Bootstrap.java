package com.aijudge.config;

import com.aijudge.common.Id;
import com.aijudge.judge.Fixtures;
import com.aijudge.problem.*;
import com.aijudge.user.*;
import org.springframework.boot.*;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class Bootstrap implements ApplicationRunner {
    private final UserMapper users;
    private final ProblemMapper problems;
    private final Settings config;
    private final BCryptPasswordEncoder encoder;
    private final Fixtures fixtures;

    public Bootstrap(UserMapper users, ProblemMapper problems, Settings config, BCryptPasswordEncoder encoder, Fixtures fixtures) {
        this.users=users;
        this.problems=problems;
        this.config=config;
        this.encoder=encoder;
        this.fixtures=fixtures;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        User teacher = users.byName(config.teacher());
        if (teacher==null) {
            if (config.teacherPassword().length()<8 || config.teacherPassword().isBlank())
                throw new IllegalStateException("首次启动请设置 TEACHER_PASSWORD，至少 8 个字符");
            users.create(config.teacher(),encoder.encode(config.teacherPassword()),"TEACHER");
            teacher = users.byName(config.teacher());
        }
        if (!teacher.teacher()) throw new IllegalStateException("教师用户名与学生冲突");
        if (!config.seed()) return;
        for (var t : fixtures.tasks()) {
            if (problems.fixture(t.code())!=null) continue;
            Id key = new Id();
            problems.create(key,teacher.id(),new Problem.Input(t.title(),t.description(),"EASY",
                    t.inputSpec(),t.outputSpec(),2000,256),t.code());
            problems.reference(key.id,t.examples().getFirst().source());
            for (var c : t.cases()) problems.addCase(new Id(),key.id,c);
            problems.status(key.id,"PUBLISHED");
        }
    }
}
