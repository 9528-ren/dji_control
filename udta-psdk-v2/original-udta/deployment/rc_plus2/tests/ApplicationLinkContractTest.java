package org.udta.fieldvision;

import java.lang.reflect.Method;

/** Catch runtime capabilities silently falling back to FieldLink default methods. */
public class ApplicationLinkContractTest {
    public static void main(String[] args) throws Exception {
        int checked=0;
        for(Method method:FieldLink.class.getDeclaredMethods()) {
            try { MsdkRuntime.class.getDeclaredMethod(method.getName(),method.getParameterTypes()); }
            catch(NoSuchMethodException ignored) { continue; }
            Method forward=MsdkApplication.class.getDeclaredMethod(method.getName(),method.getParameterTypes());
            if(forward.getReturnType()!=method.getReturnType()) throw new AssertionError(method.toString());
            checked++;
        }
        System.out.println("ApplicationLinkContractTest passed: "+checked+" runtime interfaces exposed through the actual Application entry");
    }
}
