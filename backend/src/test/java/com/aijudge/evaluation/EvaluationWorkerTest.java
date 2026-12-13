package com.aijudge.evaluation;

import com.aijudge.config.Settings;
import com.aijudge.submission.Records;
import java.lang.reflect.Proxy;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class EvaluationWorkerTest {
    @Test
    void lostClaimAcknowledgmentIsSettledBeforeAnotherPollEvenIfRecoveryFails() {
        var events=new ArrayList<String>();
        var db=(Records) Proxy.newProxyInstance(Records.class.getClassLoader(),new Class<?>[]{Records.class},
                (proxy,method,args) -> switch (method.getName()) {
                    case "interrupted" -> 0;
                    case "next" -> {
                        events.add("poll");
                        yield events.size()==1 ? 42L : null;
                    }
                    case "claim" -> {
                        events.add("claim "+args[0]);
                        throw new IllegalStateException("connection dropped after claim");
                    }
                    case "finish" -> {
                        events.add(args[1]+" "+args[0]);
                        if (events.size()==3) throw new IllegalStateException("still unavailable");
                        yield null;
                    }
                    default -> throw new AssertionError(method.getName());
                });
        var config=new Settings("","",false,Settings.JudgeMode.MOCK,"");
        var worker=new EvaluationWorker(db,null,null,null,config,null,null,null,null,null);
        worker.start();
        assertThrows(IllegalStateException.class,worker::processNext);
        assertThrows(IllegalStateException.class,worker::processNext);
        worker.processNext();
        worker.processNext();
        assertEquals(List.of("poll","claim 42","FAILED 42","FAILED 42","poll","poll"),events);
    }
}
