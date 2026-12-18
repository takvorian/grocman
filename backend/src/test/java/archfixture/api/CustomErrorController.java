package archfixture.api;

import org.springframework.boot.webmvc.error.ErrorController;
import org.springframework.web.bind.annotation.RequestMapping;

/** The error page renders errors of all requests: exempt from the access annotations (no violation). */
public class CustomErrorController implements ErrorController {

    @RequestMapping("/error")
    public void error() {
        // fixture: correct
    }
}
