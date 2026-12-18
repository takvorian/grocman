package archfixture.nativesql;

import java.util.List;
import org.springframework.data.jpa.repository.NativeQuery;

public interface NativeQueryAnnotationRepository {

    @NativeQuery("select * from test_item")
    List<Object> all();
}
