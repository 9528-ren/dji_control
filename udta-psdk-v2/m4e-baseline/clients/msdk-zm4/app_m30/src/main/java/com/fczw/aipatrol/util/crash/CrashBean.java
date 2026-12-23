package com.fczw.aipatrol.util.crash;

/**
 * 类描述：
 * 创建人： 花小宝
 * 创建时间：2020/12/17
 */
public class CrashBean {

    @Override
    public String toString() {
        return "CrashBean{" +
                "msgtype='" + msgtype + '\'' +
                ", text=" + text +
                '}';
    }

    /**
     * msgtype : text
     * text : {"content":"AndroidBug我就是我, 是不一样的烟火"}
     */


    private String msgtype;
    private TextBean text;

    public String getMsgtype() {
        return msgtype;
    }

    public void setMsgtype(String msgtype) {
        this.msgtype = msgtype;
    }

    public TextBean getText() {
        return text;
    }

    public void setText(TextBean text) {
        this.text = text;
    }

    public static class TextBean {
        /**
         * content : AndroidBug我就是我, 是不一样的烟火
         */

        private String content;

        public String getContent() {
            return content;
        }

        public void setContent(String content) {
            this.content = content;
        }
    }
}
