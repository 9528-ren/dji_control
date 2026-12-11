package com.airia.drone.update;

import java.io.Serializable;

public class UpdateMessage implements Serializable {
    public String version;
    public String size;
    public String urlPath;
    public String tip;
    public boolean isForce;
}
