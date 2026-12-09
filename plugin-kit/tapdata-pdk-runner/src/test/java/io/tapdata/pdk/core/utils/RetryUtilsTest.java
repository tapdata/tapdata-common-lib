package io.tapdata.pdk.core.utils;

import io.tapdata.PDKExCode_10;
import io.tapdata.exception.TapCodeException;
import io.tapdata.pdk.apis.context.TapConnectionContext;
import io.tapdata.pdk.apis.functions.PDKMethod;
import io.tapdata.pdk.apis.functions.connection.ErrorHandleFunction;
import io.tapdata.pdk.core.api.Node;
import io.tapdata.pdk.core.entity.params.PDKMethodInvoker;
import io.tapdata.pdk.core.error.TapPdkRunnerExCode_18;
import io.tapdata.pdk.core.monitor.PDKInvocationMonitor;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * @author lg&lt;lirufei0808@gmail.com&gt;
 * create at 2024/11/4 11:10
 */
public class RetryUtilsTest {

    @Test
    void testNonRetryLifeCycle() {

    }

    @Test
    void taskRetryOnlyBypassesMethodRetryEvenForNormallyRetryableCause() {
        IOException cause = new IOException("writer needs to be rebuilt");
        TapCodeException taskFailure = new TapCodeException(PDKExCode_10.TASK_RETRY_ONLY, cause);
        AtomicInteger attempts = new AtomicInteger();
        AtomicInteger taskRetryStarts = new AtomicInteger();
        PDKMethodInvoker invoker = PDKMethodInvoker.create()
                .retryTimes(3)
                .startRetry(taskRetryStarts::incrementAndGet)
                .runnable(() -> {
                    attempts.incrementAndGet();
                    throw new IllegalStateException(taskFailure);
                });

        TapCodeException thrown = assertThrows(TapCodeException.class,
                () -> RetryUtils.autoRetry(mock(Node.class), PDKMethod.TARGET_WRITE_RECORD, invoker));

        assertSame(taskFailure, thrown);
        assertSame(cause, thrown.getCause());
        assertEquals(1, attempts.get());
        assertEquals(1, taskRetryStarts.get());
    }

    @Test
    void taskRetryOnlyStartsTaskWindowWhenNoMethodRetriesAreConfigured() {
        TapCodeException taskFailure = new TapCodeException(PDKExCode_10.TASK_RETRY_ONLY);
        AtomicInteger taskRetryStarts = new AtomicInteger();
        PDKMethodInvoker invoker = PDKMethodInvoker.create()
                .startRetry(taskRetryStarts::incrementAndGet)
                .runnable(() -> { throw taskFailure; });

        TapCodeException thrown = assertThrows(TapCodeException.class,
                () -> PDKInvocationMonitor.invoke(
                        mock(Node.class, CALLS_REAL_METHODS), PDKMethod.TARGET_WRITE_RECORD, invoker));

        assertSame(taskFailure, thrown);
        assertEquals(1, taskRetryStarts.get());
    }

    @Test
    void ordinaryRecoverableFailureStillRetriesTheMethod() {
        AtomicInteger attempts = new AtomicInteger();
        AtomicInteger taskRetryStarts = new AtomicInteger();
        AtomicInteger taskRetryResets = new AtomicInteger();
        PDKMethodInvoker invoker = PDKMethodInvoker.create()
                .retryTimes(1)
                .retryPeriodSeconds(1)
                .startRetry(taskRetryStarts::incrementAndGet)
                .resetRetry(taskRetryResets::incrementAndGet)
                .runnable(() -> {
                    if (attempts.incrementAndGet() == 1) {
                        throw new IOException("transient method failure");
                    }
                });

        RetryUtils.autoRetry(PDKMethod.TARGET_WRITE_RECORD, invoker);

        assertEquals(2, attempts.get());
        assertEquals(1, taskRetryStarts.get());
        assertEquals(1, taskRetryResets.get());
    }

    @Nested
    class callErrorHandleFunctionIfNeedTest {
        PDKMethod method;
        String message;
        Throwable errThrowable;
        ErrorHandleFunction function;
        TapConnectionContext tapConnectionContext;
        @Test
        @DisplayName("test for CALL_ERROR_HANDLE_API_ERROR")
        void test1() throws Throwable {
            method = mock(PDKMethod.class);
            message = "test for CALL_ERROR_HANDLE_API_ERROR";
            errThrowable = new RuntimeException("test for CALL_ERROR_HANDLE_API_ERROR");
            function = mock(ErrorHandleFunction.class);
            tapConnectionContext = mock(TapConnectionContext.class);
            when(function.needRetry(tapConnectionContext, method, errThrowable)).thenThrow(RuntimeException.class);
            TapCodeException exception = assertThrows(TapCodeException.class, () -> RetryUtils.callErrorHandleFunctionIfNeed(method, message, errThrowable, function, tapConnectionContext));
            assertEquals(TapPdkRunnerExCode_18.CALL_ERROR_HANDLE_API_ERROR, exception.getCode());
        }
    }
}
