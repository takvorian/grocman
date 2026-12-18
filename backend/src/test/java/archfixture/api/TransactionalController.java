package archfixture.api;

import org.springframework.transaction.annotation.Transactional;

/** Opens transactions in the api layer, on method level (two violations). */
public class TransactionalController {

    @Transactional
    public void springTransaction() {
        // fixture
    }

    @jakarta.transaction.Transactional
    public void jtaTransaction() {
        // fixture
    }
}
