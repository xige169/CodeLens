FROM gcc:14-bookworm
COPY runner.py /opt/runner.py
RUN python3 --version && g++ --version
WORKDIR /work
USER 65534:65534
ENTRYPOINT ["python3","-I","-B","/opt/runner.py"]
