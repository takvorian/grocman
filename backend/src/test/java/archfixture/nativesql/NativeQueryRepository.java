package archfixture.nativesql;

import java.util.List;
import org.springframework.data.jpa.repository.Query;

public interface NativeQueryRepository {

    @Query(value = "select * from test_item", nativeQuery = true)
    List<Object> all();
}
