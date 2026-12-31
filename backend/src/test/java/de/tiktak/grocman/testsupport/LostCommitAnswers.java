package de.tiktak.grocman.testsupport;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.SQLException;
import javax.sql.DataSource;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.datasource.DelegatingDataSource;

/**
 * A connection that breaks while the database commits: the changes are stored, but the application gets an error.
 * Everything between the test and the real database is real, the transaction manager above all. Import it into a test
 * (which gets a context of its own) and call {@link #loseNext()} in the thread of the transaction.
 */
@TestConfiguration
public class LostCommitAnswers {

    /** SQLSTATE of a connection failure. */
    private static final String CONNECTION_FAILURE = "08006";
    private static final ThreadLocal<Boolean> LOSE = ThreadLocal.withInitial(() -> false);

    @Bean
    static BeanPostProcessor connectionsThatLoseTheAnswer() {
        return new BeanPostProcessor() {
            @Override
            public Object postProcessAfterInitialization(Object bean, String name) {
                return bean instanceof DataSource source ? new LosingDataSource(source) : bean;
            }
        };
    }

    /** The answer to the next commit of this thread is lost. */
    public static void loseNext() {
        LOSE.set(true);
    }

    private static final class LosingDataSource extends DelegatingDataSource {

        LosingDataSource(DataSource source) {
            super(source);
        }

        @Override
        public Connection getConnection() throws SQLException {
            Connection real = super.getConnection();
            return (Connection) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {Connection.class},
                    (proxy, method, arguments) -> {
                        Object result;
                        try {
                            result = method.invoke(real, arguments);
                        } catch (InvocationTargetException failed) {
                            throw failed.getCause();
                        }
                        if (method.getName().equals("commit") && LOSE.get()) {
                            LOSE.remove();
                            throw new SQLException("the connection was lost during the commit", CONNECTION_FAILURE);
                        }
                        return result;
                    });
        }
    }
}
