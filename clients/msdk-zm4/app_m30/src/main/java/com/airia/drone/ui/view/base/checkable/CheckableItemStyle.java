package com.airia.drone.ui.view.base.checkable;

public class CheckableItemStyle {
    private boolean multiChoice;
    private boolean darkMode;

    private CheckableItemStyle() {
    }

    public boolean isMultiChoice() {
        return multiChoice;
    }

    public boolean isDarkMode() {
        return darkMode;
    }

    public static class CheckableItemStyleBuilder {
        private CheckableItemStyle mItem;

        public CheckableItemStyleBuilder() {
            mItem = new CheckableItemStyle();
        }

        public CheckableItemStyleBuilder setMultiChoice(boolean multiChoice) {
            mItem.multiChoice = multiChoice;
            return this;
        }

        public CheckableItemStyleBuilder setDarkMode(boolean darkMode) {
            mItem.darkMode = darkMode;
            return this;
        }

        public CheckableItemStyle build() {
            return mItem;
        }
    }
}
