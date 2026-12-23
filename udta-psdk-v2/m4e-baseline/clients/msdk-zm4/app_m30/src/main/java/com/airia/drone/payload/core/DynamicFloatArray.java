package com.airia.drone.payload.core;

/**
 * 动态扩容浮点数组，支持高效尾部插入和随机访问
 */
public class DynamicFloatArray {
    private float[] data;         // 存储浮点数的数组
    private int size;            // 当前已存储元素数量
    private final float growthFactor; // 扩容增长因子（建议 1.5~2.0）

    // 默认初始化容量为10，增长因子1.5
    public DynamicFloatArray() {
        this(10, 1.5f);
    }

    // 自定义初始容量
    public DynamicFloatArray(int initialCapacity) {
        this(initialCapacity, 1.5f);
    }

    // 自定义初始容量和增长因子
    public DynamicFloatArray(int initialCapacity, float growthFactor) {
        if (initialCapacity <= 0) throw new IllegalArgumentException("初始容量必须大于0");
        if (growthFactor <= 1.0) throw new IllegalArgumentException("增长因子必须大于1");
        
        this.data = new float[initialCapacity];
        this.size = 0;
        this.growthFactor = growthFactor;
    }

    public void enlargeIfNesesssary(int targetCount) {
        if (size == 0) {
            return;
        }
        int count = targetCount / size;
        if (count > 0 && targetCount % size != 0) {
            count++;
        }
        for (int i = 0; i < count; i++) {
            append(get(), size());
        }
    }

    // 清空数组
    public void clear() {
        size = 0;
    }

    // 添加元素到数组尾部
    public int append(float value) {
        // 检查是否需要扩容
        if (size == data.length) {
            resize();
        }
        data[size++] = value;

        return size;
    }

    public int append(float[] values, int length) {
        int required = size + length;
        if (required > data.length) {
            // 预扩容：一次性扩容所需空间
            resize(required - data.length);
        }
        System.arraycopy(values, 0, data, size, length);
        size += length;

        return size;
    }

    // 添加多个元素到数组尾部
    public int append(float[] values) {
        return append(values, values.length);
    }

    private void resize() {
        resize(1);
    }

    // 扩容核心逻辑
    private void resize(int appendSize) {
        int oldCapacity = data.length;
        // 计算新容量：同时考虑增长因子和需要添加的元素数量
        int minRequired = oldCapacity + appendSize;
        int newCapacity = Math.max(
            (int)(oldCapacity * growthFactor),
            minRequired  // 确保至少能满足本次添加需求
        );
        float[] newData = new float[newCapacity];
        System.arraycopy(data, 0, newData, 0, size);
        data = newData;
    }

    // 获取指定位置元素
    public float get(int index) {
        checkIndexBounds(index);
        return data[index];
    }

    // 获取所有元素
    public float[] get() {
        return data;
    }

    // 获取当前元素数量
    public int size() {
        return size;
    }

    // 索引边界检查
    private void checkIndexBounds(int index) {
        if (index < 0 || index >= size) {
            throw new IndexOutOfBoundsException(
                "索引范围错误: " + index + "，当前数组大小: " + size
            );
        }
    }

    // 调试用字符串表示
    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < size; i++) {
            sb.append(data[i]);
            if (i < size - 1) sb.append(", ");
        }
        sb.append("]");
        return sb.toString();
    }

    // 示例用法
    public static void main(String[] args) {
        DynamicFloatArray arr = new DynamicFloatArray(3, 1.5f);
        
        // 添加元素演示扩容
        for (int i = 0; i < 10; i++) {
            arr.append(i * 0.1f);
            System.out.println("添加元素后: " + arr);
            System.out.println("当前容量: " + arr.data.length);
        }
        
        // 随机访问测试
        System.out.println("\n第5个元素: " + arr.get(5));
    }
}