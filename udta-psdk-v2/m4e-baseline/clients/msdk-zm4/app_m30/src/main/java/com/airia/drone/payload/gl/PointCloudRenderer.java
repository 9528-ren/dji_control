package com.airia.drone.payload.gl;

import android.content.Context;
import android.opengl.GLES30;
import android.opengl.GLSurfaceView;
import android.opengl.Matrix;
import android.util.Log;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.List;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

public class PointCloudRenderer implements GLSurfaceView.Renderer {
    public enum ViewMode {
        FREE, TOP, FRONT, SIDE
    }
    
    private final Context context;
    private int pointCount;
    private int program;

    private int vboId = 0; // VBO句柄
    private List<PointCloudParser.Point> pointList; // 保存点云数据

    // 矩阵
    private final float[] mvpMatrix = new float[16];
    private final float[] projectionMatrix = new float[16];
    private final float[] viewMatrix = new float[16];
    private final float[] modelMatrix = new float[16];
    private final float[] viewProjectionMatrix = new float[16];

    // 相机参数
    private float cameraDistance = 5.0f;
    private float cameraAngleX = 0.0f;
    private float cameraAngleY = 0.0f;
    private ViewMode currentViewMode = ViewMode.FREE;
    
    // 点云边界
    private float minX = Float.MAX_VALUE, maxX = Float.MIN_VALUE;
    private float minY = Float.MAX_VALUE, maxY = Float.MIN_VALUE;
    private float minZ = Float.MAX_VALUE, maxZ = Float.MIN_VALUE;
    private float centerX, centerY, centerZ;
    private float boundingRadius;

    // 屏幕尺寸
    private int viewportWidth = 1;
    private int viewportHeight = 1;

    public PointCloudRenderer(Context context, List<PointCloudParser.Point> points) {
        this.context = context;
        this.pointList = points;
        calculateBoundingBox(points);
    }

    private void calculateBoundingBox(List<PointCloudParser.Point> points) {
        // 计算点云边界
        for (PointCloudParser.Point point : points) {
            minX = Math.min(minX, point.x);
            maxX = Math.max(maxX, point.x);
            minY = Math.min(minY, point.y);
            maxY = Math.max(maxY, point.y);
            minZ = Math.min(minZ, point.z);
            maxZ = Math.max(maxZ, point.z);
        }
        
        centerX = (minX + maxX) / 2.0f;
        centerY = (minY + maxY) / 2.0f;
        centerZ = (minZ + maxZ) / 2.0f;
        
        // 计算包围球半径
        boundingRadius = 0;
        for (PointCloudParser.Point point : points) {
            float dx = point.x - centerX;
            float dy = point.y - centerY;
            float dz = point.z - centerZ;
            float dist = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (dist > boundingRadius) {
                boundingRadius = dist;
            }
        }
        
        // 确保最小包围半径
        if (boundingRadius < 0.1f) boundingRadius = 1.0f;
        
        // 初始相机距离基于包围球半径
        cameraDistance = boundingRadius * 3.0f;
    }

    private void initPointData(List<PointCloudParser.Point> points) {
        pointCount = points.size();
        if (pointCount == 0) {
            return;
        }
        float[] vertexData = new float[pointCount * 6]; // x,y,z,r,g,b
        int index = 0;
        for (PointCloudParser.Point point : points) {
            vertexData[index++] = point.x;
            vertexData[index++] = point.y;
            vertexData[index++] = point.z;
            vertexData[index++] = point.r;
            vertexData[index++] = point.g;
            vertexData[index++] = point.b;
        }
        // 创建VBO并上传数据
        if (vboId != 0) {
            int[] old = new int[]{vboId};
            GLES30.glDeleteBuffers(1, old, 0);
            vboId = 0;
        }
        int[] buffers = new int[1];
        GLES30.glGenBuffers(1, buffers, 0);
        vboId = buffers[0];
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vboId);
        ByteBuffer bb = ByteBuffer.allocateDirect(vertexData.length * 4);
        bb.order(ByteOrder.nativeOrder());
        FloatBuffer fb = bb.asFloatBuffer();
        fb.put(vertexData);
        fb.position(0);
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, vertexData.length * 4, fb, GLES30.GL_STATIC_DRAW);
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0);
    }

    @Override
    public void onSurfaceCreated(GL10 gl, EGLConfig config) {
        GLES30.glClearColor(0.1f, 0.1f, 0.1f, 1.0f);
        GLES30.glEnable(GLES30.GL_DEPTH_TEST);
        initShaders();
        initPointData(pointList); // 只在OpenGL上下文建立后创建VBO
    }

    @Override
    public void onSurfaceChanged(GL10 gl, int width, int height) {
        this.viewportWidth = width;
        this.viewportHeight = height;
        
        GLES30.glViewport(0, 0, width, height);
        updateProjectionMatrix();
    }
    
    private void updateProjectionMatrix() {
        float ratio = (float) viewportWidth / viewportHeight;
        
        // 根据包围球半径调整近/远平面
        float near = Math.max(0.1f, boundingRadius * 0.1f);
        float far = boundingRadius * 20.0f;
        
        // 确保远平面足够大
        far = Math.max(far, near + boundingRadius * 10.0f);
        
        // 使用正交投影或透视投影
        if (currentViewMode == ViewMode.TOP || 
            currentViewMode == ViewMode.FRONT || 
            currentViewMode == ViewMode.SIDE) {
            
            // 正交投影 - 确保完整显示点云
            float orthoSize = boundingRadius * 1.2f;
            if (ratio > 1) {
                Matrix.orthoM(projectionMatrix, 0, 
                        -orthoSize * ratio, orthoSize * ratio, 
                        -orthoSize, orthoSize, 
                        -far, far);
            } else {
                Matrix.orthoM(projectionMatrix, 0, 
                        -orthoSize, orthoSize, 
                        -orthoSize / ratio, orthoSize / ratio, 
                        -far, far);
            }
        } else {
            // 透视投影
            Matrix.frustumM(projectionMatrix, 0, 
                    -ratio, ratio, 
                    -1, 1, 
                    near, far);
        }
    }

    @Override
    public void onDrawFrame(GL10 gl) {
        if (pointCount == 0) {
            return;
        }
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT | GLES30.GL_DEPTH_BUFFER_BIT);

        // 计算视图矩阵
        updateViewMatrix();

        // 计算MVP矩阵
        Matrix.multiplyMM(viewProjectionMatrix, 0, projectionMatrix, 0, viewMatrix, 0);
        Matrix.multiplyMM(mvpMatrix, 0, viewProjectionMatrix, 0, modelMatrix, 0);

        // 绘制点云
        GLES30.glUseProgram(program);
        int mvpHandle = GLES30.glGetUniformLocation(program, "uMVPMatrix");
        GLES30.glUniformMatrix4fv(mvpHandle, 1, false, mvpMatrix, 0);
    
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vboId);
    
        int positionHandle = GLES30.glGetAttribLocation(program, "aPosition");
        GLES30.glEnableVertexAttribArray(positionHandle);
        GLES30.glVertexAttribPointer(positionHandle, 3, GLES30.GL_FLOAT, false, 24, 0);
    
        int colorHandle = GLES30.glGetAttribLocation(program, "aColor");
        GLES30.glEnableVertexAttribArray(colorHandle);
        GLES30.glVertexAttribPointer(colorHandle, 3, GLES30.GL_FLOAT, false, 24, 12);
    
        GLES30.glDrawArrays(GLES30.GL_POINTS, 0, pointCount);
    
        GLES30.glDisableVertexAttribArray(positionHandle);
        GLES30.glDisableVertexAttribArray(colorHandle);
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0);
    }

    private void updateViewMatrix() {
        switch (currentViewMode) {
            case FREE:
                updateFreeViewMatrix();
                break;
            case TOP:
                updateTopViewMatrix();
                break;
            case FRONT:
                updateFrontViewMatrix();
                break;
            case SIDE:
                updateSideViewMatrix();
                break;
        }
    }
    
    private void updateFreeViewMatrix() {
        Matrix.setIdentityM(viewMatrix, 0);
        Matrix.setIdentityM(modelMatrix, 0);
        
        // 将模型中心移到原点
        Matrix.translateM(modelMatrix, 0, -centerX, -centerY, -centerZ);
        
        // 相机位置
        Matrix.translateM(viewMatrix, 0, 0, 0, -cameraDistance);
        Matrix.rotateM(viewMatrix, 0, cameraAngleX, 1, 0, 0);
        Matrix.rotateM(viewMatrix, 0, cameraAngleY, 0, 0, 1);
    }
    
    private void updateTopViewMatrix() {
        Matrix.setIdentityM(viewMatrix, 0);
        Matrix.setIdentityM(modelMatrix, 0);
        
        // 将模型中心移到原点
        Matrix.translateM(modelMatrix, 0, -centerX, -centerY, -centerZ);
        
        // 俯视图：从上方向下看
        float eyeX = centerX;
        float eyeY = centerY + boundingRadius * 2.0f; // 确保在点云上方
        float eyeZ = centerZ;
        float lookX = centerX;
        float lookY = centerY;
        float lookZ = centerZ;
        float upX = 0, upY = 0, upZ = -1; // Z轴向下作为上方向
        
        Matrix.setLookAtM(viewMatrix, 0, 
                eyeX, eyeY, eyeZ, 
                lookX, lookY, lookZ, 
                upX, upY, upZ);
    }
    
    private void updateFrontViewMatrix() {
        Matrix.setIdentityM(viewMatrix, 0);
        Matrix.setIdentityM(modelMatrix, 0);
        
        // 将模型中心移到原点
        Matrix.translateM(modelMatrix, 0, -centerX, -centerY, -centerZ);
        
        // 正视图：从正前方看
        float eyeX = centerX;
        float eyeY = centerY;
        float eyeZ = centerZ + boundingRadius * 2.0f; // 确保在点云前方
        float lookX = centerX;
        float lookY = centerY;
        float lookZ = centerZ;
        float upX = 0, upY = 1, upZ = 0; // Y轴向上
        
        Matrix.setLookAtM(viewMatrix, 0, 
                eyeX, eyeY, eyeZ, 
                lookX, lookY, lookZ, 
                upX, upY, upZ);
    }
    
    private void updateSideViewMatrix() {
        Matrix.setIdentityM(viewMatrix, 0);
        Matrix.setIdentityM(modelMatrix, 0);
        
        // 将模型中心移到原点
        Matrix.translateM(modelMatrix, 0, -centerX, -centerY, -centerZ);
        
        // 侧视图：从右侧看
        float eyeX = centerX + boundingRadius * 2.0f; // 确保在点云右侧
        float eyeY = centerY;
        float eyeZ = centerZ;
        float lookX = centerX;
        float lookY = centerY;
        float lookZ = centerZ;
        float upX = 0, upY = 1, upZ = 0; // Y轴向上
        
        Matrix.setLookAtM(viewMatrix, 0, 
                eyeX, eyeY, eyeZ, 
                lookX, lookY, lookZ, 
                upX, upY, upZ);
    }

    private void initShaders() {
        // 使用自适应点大小
        String vertexShaderCode =
                "uniform mat4 uMVPMatrix;" +
                "attribute vec4 aPosition;" +
                "attribute vec3 aColor;" +
                "varying vec3 vColor;" +
                "void main() {" +
                "  gl_Position = uMVPMatrix * aPosition;" +
                // 自适应点大小 - 基于距离和包围球半径
                "  float dist = length(gl_Position.xyz);" +
                "  gl_PointSize = max(1.0, 10.0 - dist * 0.05);" +
                "  vColor = aColor;" +
                "}";

        String fragmentShaderCode =
                "precision mediump float;" +
                "varying vec3 vColor;" +
                "void main() {" +
                // 圆形点渲染
                "  vec2 circCoord = 2.0 * gl_PointCoord - 1.0;" +
                "  if (dot(circCoord, circCoord) > 1.0) discard;" +
                "  gl_FragColor = vec4(vColor, 1.0);" +
                "}";

        int vertexShader = loadShader(GLES30.GL_VERTEX_SHADER, vertexShaderCode);
        int fragmentShader = loadShader(GLES30.GL_FRAGMENT_SHADER, fragmentShaderCode);

        program = GLES30.glCreateProgram();
        GLES30.glAttachShader(program, vertexShader);
        GLES30.glAttachShader(program, fragmentShader);
        GLES30.glLinkProgram(program);
        
        // 检查链接错误
        int[] linkStatus = new int[1];
        GLES30.glGetProgramiv(program, GLES30.GL_LINK_STATUS, linkStatus, 0);
        if (linkStatus[0] != GLES30.GL_TRUE) {
            String error = GLES30.glGetProgramInfoLog(program);
            Log.e("Shader", "Program link error: " + error);
        }
    }

    private int loadShader(int type, String shaderCode) {
        int shader = GLES30.glCreateShader(type);
        GLES30.glShaderSource(shader, shaderCode);
        GLES30.glCompileShader(shader);
        
        // 检查编译错误
        int[] compiled = new int[1];
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, compiled, 0);
        if (compiled[0] == 0) {
            String error = GLES30.glGetShaderInfoLog(shader);
            Log.e("Shader", "Shader compilation error: " + error);
        }
        
        return shader;
    }

    // 相机控制方法 - 缩放
    public void zoom(float scaleFactor) {
        // scaleFactor < 1 表示缩小，> 1 表示放大
        // 反转缩放方向：缩放因子越大，相机距离越小（靠近物体）
        float zoomFactor = 1.0f / scaleFactor;
        
        // 限制缩放范围
        float minDistance = boundingRadius * 0.5f;
        float maxDistance = boundingRadius * 10.0f;
        
        cameraDistance *= zoomFactor;
        
        // 确保在合理范围内
        if (cameraDistance < minDistance) cameraDistance = minDistance;
        if (cameraDistance > maxDistance) cameraDistance = maxDistance;
    }

    public void rotate(float dx, float dy) {
        // 只在自由视图模式下允许旋转
        if (currentViewMode == ViewMode.FREE) {
            cameraAngleY += dx * 0.5f;
            cameraAngleX += dy * 0.5f;
            //cameraAngleX = Math.max(-90, Math.min(cameraAngleX, 90));
        }
    }
    
    // 设置视图模式
    public void setViewMode(ViewMode mode) {
        currentViewMode = mode;
        updateProjectionMatrix(); // 更新投影矩阵
        
        // 重置相机距离
        if (mode != ViewMode.FREE) {
            cameraDistance = boundingRadius * 3.0f;
        }
    }
    
    // 重置相机
    public void resetCamera() {
        cameraAngleX = 0.0f;
        cameraAngleY = 0.0f;
        cameraDistance = boundingRadius * 3.0f;
        currentViewMode = ViewMode.FREE;
        updateProjectionMatrix();
    }
    
    // 获取当前视图模式
    public ViewMode getViewMode() {
        return currentViewMode;
    }
    
    // 获取相机距离（用于调试）
    public float getCameraDistance() {
        return cameraDistance;
    }
}