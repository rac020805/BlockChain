package BlockChain;

import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.net.Inet4Address;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;

public class BCNode {
	private ArrayList<Block> blockchain; // list of blocks
	private int N = 5;
	
	// sockets
	private ServerSocket serverSocket;
	private ArrayList<Socket> connections;
	private ArrayList<ObjectOutputStream> outputStreams;
	private ArrayList<ObjectInputStream> inputStreams;
	
	// constructor
	@SuppressWarnings("unchecked")
	public BCNode(int port, List<Integer> remotePorts) {
		// initialize lists
		connections = new ArrayList<>();
		inputStreams = new ArrayList<>();
		outputStreams = new ArrayList<>();
		
		// start the server socket
		try {
			serverSocket = new ServerSocket(port);
			System.out.println("Server listening on port " + port);
		} catch (IOException e) {e.printStackTrace();}
		
		if (serverSocket == null || serverSocket.isClosed()) {
		    System.err.println("Error: Could not open server socket on port " + port);
		    System.exit(1);
		}
		
		if(remotePorts.isEmpty()) { // if first node and not connecting to anyone, create a default chain with the GenesisBlock
			blockchain = new ArrayList<>();
			Block genesisBlock = new Block();
			blockchain.add(genesisBlock);
		} else { // node joining the system, obtain the entire chain from the nodes we are connecting to
			ArrayList<Block> longestChain = null;
			int maxLength = 0;
			
			// Connect to all remote ports
			for (int remotePort : remotePorts) {
				try {
					Socket socket = new Socket("127.0.0.1", remotePort);
					connections.add(socket);
					
					ObjectOutputStream out = new ObjectOutputStream(socket.getOutputStream());
		            out.flush();
					ObjectInputStream in = new ObjectInputStream(socket.getInputStream());
				
		            outputStreams.add(out);
		            inputStreams.add(in);
		            
					out.writeObject("REQUEST_CHAIN");
					out.flush();
					
					ArrayList<Block> receivedChain = (ArrayList<Block>)in.readObject();
					
					// Keep the longest valid chain
					if (receivedChain != null && receivedChain.size() > maxLength) {
						if (validateChain(receivedChain)) {
							longestChain = receivedChain;
							maxLength = receivedChain.size();
							System.out.println("Received chain of length " + maxLength + " from port " + remotePort);
						} else {
							System.out.println("Received invalid chain from port " + remotePort);
						}
					}
					
					// start the read handler for this connection
					new Thread(new ReadHandler(in, out)).start();
				} catch (IOException | ClassNotFoundException e) {
					e.printStackTrace();
					System.err.println("Failed to connect to remote port " + remotePort);
				}
			}
			
			// Use the longest chain we received
			if (longestChain != null) {
				blockchain = longestChain;
				System.out.println("Starting with blockchain of length " + blockchain.size());
			} else {
				// If we couldn't get any chain, create genesis
				System.out.println("Could not obtain chain from any peer. Creating genesis block.");
				blockchain = new ArrayList<>();
				Block genesisBlock = new Block();
				blockchain.add(genesisBlock);
			}
		}
		
		// start the connection handler thread
		Thread connectionThread = new Thread(new ConnectionHandler());
		connectionThread.start();
	}
	
	// add block method: takes the given block and prepares it to be added to the chain
	public void addBlock(Block b) {
	    synchronized(blockchain) {
	        // get the hash of the previous block
	        Block prevBlock = blockchain.get(blockchain.size()-1);
	        String prevHash = prevBlock.getHash();
	        b.setPrevHash(prevHash);
	        
	        // mine the block
	        mineBlock(b, N);
	        
	        // validate the block
	        validate(N, b, prevBlock);
	        
	        // place block on the blockchain
	        blockchain.add(b);
	        
	        // Copy outputStreams while holding blockchain lock
	        List<ObjectOutputStream> streamsCopy;
	        synchronized(outputStreams) {
	            streamsCopy = new ArrayList<>(outputStreams);
	        }
	        
	        // Broadcast (still inside blockchain lock, but not holding outputStreams lock)
	        for (ObjectOutputStream out : streamsCopy) {
	            try {
	                out.writeObject(b);
	                out.flush();
	                out.reset();
	            } catch(IOException e) {
	                System.out.println("Failed to send block to peer - connection may be dead");
	            }
	        }
	    }
	}
	
	// mineBlock helper method for addBlock
	public void mineBlock(Block b, int N) {
		// produce a String with many zeros
	    String prefixZeros = new String(new char[N]).replace('\0', '0');
	    
	    // repeatedly generate hashes for the block until one of them is lower than a given threshold
	    while (!b.getHash().substring(0, N).equals(prefixZeros)) {
	        b.setNonce(b.getNonce() + 1); // increase the nonce every time the hash is too big
	        b.setHash(); // recalculate the hash
	    }
	    System.out.println("Block mined: " + b.getHash());
	}
	
	// validation function
	public boolean validate(int N, Block current, Block prev) {
		String prefixZeros = new String(new char[N]).replace('\0', '0');
		// check if the block has the correct hash stored in it
		if (!current.getHash().equals(current.calculateBlockHash())) {
			System.out.println("Invalid hash");
			return false;
		}
		
		// check if the block has the correct previousHash
		if(!current.getPrevHash().equals(prev.getHash())) {
			System.out.println("Invalid previous hash");
			return false;
		}
		
		// check if the block's hash meets the PoW condition
		if(!current.getHash().substring(0, N).equals(prefixZeros)) {
			System.out.println("Block not properly mined.");
			return false;
		}
		
		return true;
	}
	
	// helper method to validate the whole chain
    private boolean validateChain(ArrayList<Block> chain) {
        if (chain.isEmpty()) return false;
        
        // Check genesis block
        Block genesis = chain.get(0);
        if (!genesis.getPrevHash().equals("0")) return false;
        
        // Check each subsequent block
        for (int i = 1; i < chain.size(); i++) {
            Block current = chain.get(i);
            Block prev = chain.get(i - 1);
            
            if (!validate(N, current, prev)) {
                return false;
            }
        }
        return true;
    }
	
	// print the blockchain for debugging
    public String printChain() {
    	String chainToPrint = "";
    	
    	synchronized(blockchain) {
	    	chainToPrint += "\n----- Blockchain -----";
	    	for (int i = 0; i < blockchain.size(); i++) {
	    		chainToPrint += "Block " + i + ":\n" + blockchain.get(i).toString() + "\n";
	    	}
    	}
    	
    	return chainToPrint;
    }
    
    private class ConnectionHandler implements Runnable {
    	@Override
    	public void run() {
    		while (true) {
    			try {
    				// wait for a connection
    				Socket newConnection = serverSocket.accept();
    				System.out.println("\nAccepted new connection from " + newConnection);
    				
    				ObjectInputStream in = new ObjectInputStream(newConnection.getInputStream());
    				ObjectOutputStream out = new ObjectOutputStream(newConnection.getOutputStream());
    				out.flush();
    				
    				synchronized(connections) {
    					connections.add(newConnection);
    					synchronized(outputStreams) {
    						outputStreams.add(out);
    						synchronized(inputStreams) {
    							inputStreams.add(in);
    						}
    					}
    				}
    				
    				// start reading from the new connection
    				new Thread(new ReadHandler(in, out)).start();
    			} catch(IOException e) {e.printStackTrace();}
    		}
    	}
    }
    
    private class ReadHandler implements Runnable {
        private ObjectInputStream in;
        private ObjectOutputStream out;

        public ReadHandler(ObjectInputStream in, ObjectOutputStream out) {
            this.in = in;
            this.out = out;
        }

        @Override
        public void run() {
            try {
                while(true) {
                    Object obj = in.readObject();

                    if (obj instanceof String) { // received a request
                        String msg = (String) obj;
                        if (msg.equals("REQUEST_CHAIN")) { 
                            synchronized(blockchain) {
                                out.writeObject(blockchain);
                                out.flush();
                                out.reset();
                                System.out.println("Sent blockchain to requester");
                            }
                        }
                    } 
                    else if (obj instanceof Block) { // received a block
                        Block incomingBlock = (Block) obj;

                        synchronized(blockchain) {
                            Block lastBlock = blockchain.get(blockchain.size() - 1);

                            // Check if block extends our current chain
                            if (incomingBlock.getPrevHash().equals(lastBlock.getHash()) &&
                                validate(N, incomingBlock, lastBlock)) {

                                blockchain.add(incomingBlock);
                                System.out.println("Received and added valid block: " + incomingBlock.getHash());
                                
                                // Copy outputStreams to avoid holding multiple locks
                                List<ObjectOutputStream> streamsCopy;
                                synchronized(outputStreams) {
                                    streamsCopy = new ArrayList<>(outputStreams);
                                }
                                
                                // Forward to other peers (except sender)
                                for (ObjectOutputStream peerOut : streamsCopy) {
                                    if (peerOut != out) {
                                        try {
                                            peerOut.writeObject(incomingBlock);
                                            peerOut.flush();
                                            peerOut.reset();
                                        } catch (IOException e) {
                                            System.out.println("Failed to forward block to peer - connection may be dead");
                                        }
                                    }
                                }
                            } else {
                                // Potential fork detected - request full chain from sender
                                System.out.println("Block doesn't extend chain - potential fork detected");
                                System.out.println("Requesting full chain from peer...");
                                
                                try {
                                    out.writeObject("REQUEST_CHAIN");
                                    out.flush();
                                    
                                    Object response = in.readObject();
                                    if (response instanceof ArrayList) {
                                        @SuppressWarnings("unchecked")
                                        ArrayList<Block> peerChain = (ArrayList<Block>) response;
                                        
                                        // Compare chain lengths and validity
                                        if (validateChain(peerChain)) {
                                            boolean shouldReplace = false;
                                            
                                            if (peerChain.size() > blockchain.size()) {
                                                // Peer chain is longer - replace
                                                System.out.println("Peer has longer valid chain (" + peerChain.size() + 
                                                                 " vs " + blockchain.size() + "). Replacing our chain.");
                                                shouldReplace = true;
                                            } else if (peerChain.size() == blockchain.size()) {
                                                // Same length - keep our chain
                                                System.out.println("Tie in chain length. Keeping our chain (first-seen rule).");
                                                shouldReplace = false;
                                            } else {
                                                System.out.println("Our chain is longer. Keeping our chain.");
                                            }
                                            
                                            if (shouldReplace) {
                                                blockchain = peerChain;
                                                
                                                // Broadcast the new chain to other peers
                                                List<ObjectOutputStream> streamsCopy;
                                                synchronized(outputStreams) {
                                                    streamsCopy = new ArrayList<>(outputStreams);
                                                }
                                                
                                                for (ObjectOutputStream peerOut : streamsCopy) {
                                                    if (peerOut != out) {
                                                        try {
                                                            for (Block b : blockchain) {
                                                                peerOut.writeObject(b);
                                                                peerOut.flush();
                                                                peerOut.reset();
                                                            }
                                                        } catch (IOException e) {
                                                            System.out.println("Failed to broadcast chain to peer");
                                                        }
                                                    }
                                                }
                                            }
                                        } else {
                                            System.out.println("Peer chain is invalid. Keeping our chain.");
                                        }
                                    }
                                } catch (Exception e) {
                                    System.out.println("Error resolving fork: " + e.getMessage());
                                }
                            }
                        }
                    } 
                    else {
                        System.out.println("Received invalid object - discarded");
                    }
                }
            } catch(IOException | ClassNotFoundException e) {
                String errorMsg = e.getMessage() != null ? e.getMessage() : "Peer disconnected";
                System.out.println("\n[Connection lost]: " + errorMsg);
                
                // Clean up all references to this connection
                synchronized(connections) {
                    // Find and remove the socket associated with these streams
                    for (int i = 0; i < connections.size(); i++) {
                        try {
                            Socket s = connections.get(i);
                            if (s.isClosed() || !s.isConnected()) {
                                connections.remove(i);
                                i--; // Adjust index after removal
                            }
                        } catch (Exception ex) {
                            // Socket might be in bad state, remove it
                            connections.remove(i);
                            i--;
                        }
                    }
                }

                synchronized(inputStreams) { inputStreams.remove(in); }
                synchronized(outputStreams) { outputStreams.remove(out); }
                
                try { in.close(); out.close(); } catch(IOException ex) {}
                
                System.out.println("Cleaned up failed connection. Continuing operation.");
            }
        }
    }
    
    @Override
    public String toString() {
    	return printChain();
    }
    
    public static void main(String[] args) {
        Scanner keyScan = new Scanner(System.in);
        
        // Grab my port number on which to start this node
        System.out.print("Enter port to start (on current IP): ");
        int myPort = keyScan.nextInt();
        
        // Need to get what other Nodes to connect to
        System.out.print("Enter remote ports (current IP is assumed): ");
        keyScan.nextLine(); // skip the NL at the end of the previous scan int
        String line = keyScan.nextLine();
        List<Integer> remotePorts = new ArrayList<Integer>();
        if (line != "") {
            String[] splitLine = line.split(" ");
            for (int i=0; i<splitLine.length; i++) {
                remotePorts.add(Integer.parseInt(splitLine[i]));
            }
        }
        // Create the Node
        BCNode n = new BCNode(myPort, remotePorts);
        
        String ip = "";
        try {
             ip = Inet4Address.getLocalHost().getHostAddress();
        } catch (UnknownHostException e) {
            e.printStackTrace();
            System.exit(1);
        }
        
        System.out.println("Node started on " + ip + ": " + myPort);
        
        // Node command line interface
        while(true) {
            System.out.println("\nNODE on port: " + myPort);
            System.out.println("1. Display Node's blockchain");
            System.out.println("2. Create/mine new Block");
            System.out.println("3. Kill Node");
            System.out.print("Enter option: ");
            int in = keyScan.nextInt();
            
            if (in == 1) {
                System.out.println(n);
                
            } else if (in == 2) {
                // Grab the information to put in the block
                System.out.print("Enter information for new Block: ");
                String blockInfo = keyScan.next();
                Block b = new Block(blockInfo);
                n.addBlock(b);
                
            } else if (in == 3) {
                // Take down the whole virtual machine (and all the threads)
                //   for this Node.  If we just let main end, it would leave
                //   up the Threads the node created.
                keyScan.close();
                System.exit(0);
            }
        }
    }
}