package com.planwol.app;

/** JVM checks for the push transports; servers are the Node fakes in tests/. */
public final class TestPush {
    public static void main(String[] args) throws Exception {
        SmtpSender.send("127.0.0.1", 2525, "none", "user", "pass",
                "from@test.local", "to@test.local", "测试主题", "你好，世界");
        HttpSender.post("http://127.0.0.1:19080/wecom", "application/json; charset=utf-8",
                HttpSender.wecomBody("hello \"world\"\nline2"), null, null);
        HttpSender.post("http://127.0.0.1:19080/serverchan", "application/x-www-form-urlencoded",
                HttpSender.serverChanBody("标题 1", "正文\n第二行"), null, null);
        HttpSender.post("http://127.0.0.1:19080/hook", "application/json; charset=utf-8",
                HttpSender.webhookBody("{\"e\":\"{event}\",\"m\":\"{message}\"}", "事件", "消息 \"x\"", "t"),
                "Authorization", "Bearer token-1");
        System.out.println("push checks passed");
    }
}
