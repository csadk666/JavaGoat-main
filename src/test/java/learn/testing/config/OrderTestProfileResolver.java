package learn.testing.config;

import org.springframework.test.context.ActiveProfilesResolver;

/** Keep local runs unchanged; CI explicitly selects -Dtest.profile=ci. */
public class OrderTestProfileResolver implements ActiveProfilesResolver {
    @Override
    public String[] resolve(Class<?> testClass) {
        String profile = System.getProperty("test.profile", "local");
        if (!"local".equals(profile) && !"ci".equals(profile)) {
            throw new IllegalArgumentException("test.profile must be local or ci");
        }
        return new String[]{profile};
    }
}
