package com.fczw.aipatrol.autopilot;
public class Node<T> {
    private T _next;
    private T _prev;

    public T getNext(){
        return this._next;
    }

    public void setNext(T next){
        this._next = next;
    }

    public T getPrev(){
        return this._prev;
    }

    public void setPrev(T prev){
        this._prev = prev;
    }
}
