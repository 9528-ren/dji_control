package com.fczw.aipatrol.util;

import java.util.Arrays;
import java.util.function.Predicate;

public class CheckUserUtil {
    public static boolean isTest(String userName) {
        if (userName == null) {
            return false;
        }
        String[] names = {"zyc", "baopeng", "ys1", "ys2", "ys3", "zhaoliang01", "ys4", "ys5", "ys6"};
        return Arrays.stream(names).anyMatch(new Predicate<String>() {
            @Override
            public boolean test(String s) {
                return s.equals(userName);
            }
        });
    }
}
